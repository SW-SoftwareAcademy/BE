package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberAddress;
import com.jogakbo.domain.member.repository.MemberAddressRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.dto.request.BoardingRequest;
import com.jogakbo.domain.participation.dto.response.BoardingQuote;
import com.jogakbo.domain.participation.dto.response.BoardingResponse;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.domain.participation.repository.ParticipationCardRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.participation.repository.ParticipationWalletRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.common.ExchangeRates;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Set;


import static com.jogakbo.domain.participation.entity.ParticipationStatus.WAITING;

@Service
@RequiredArgsConstructor
public class BoardingService {
    private static final Set<String> USDC_COUNTRIES = Set.of("US", "JP", "PH");

    private final MemberAccess members;
    private final MemberAddressRepository addresses;
    private final ProjectRepository projects;
    private final ProjectCountryRepository countries;
    private final ParticipationRepository tickets;
    private final ParticipationCardRepository cards;
    private final ParticipationWalletRepository wallets;
    private final PaymentLifecycleService paymentLifecycle;
    private final ExchangeRates exchangeRates;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BoardingQuote quote(Long memberId, long projectId, int quantity) {
        Member member = members.findFan(memberId);
        Project project = projects.findByIdAndStatusIn(projectId, ProjectStatus.VISIBLE_CONTENT)
                .orElseThrow(() -> new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND));
        boolean waiting = validateProject(project, quantity, LocalDateTime.now());
        ProjectCountry country = destination(projectId, member.getCountryCode());
        long waitingCount = waiting ? tickets.countByProjectIdAndCountryCodeAndStatus(projectId, country.getCountryCode(), WAITING) : 0;
        Integer nextNumber = waiting ? tickets.lastWaitingNumber(projectId, country.getCountryCode()) + 1 : null;
        return BoardingPricing.calculate(project, country, quantity)
                .response(project, country, quantity, waiting, waitingCount, nextNumber,
                        exchangeRates.displayQuote(member.getDisplayCurrency()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BoardingResponse board(Long memberId, long projectId, BoardingRequest request) {
        Member member = members.lockFan(memberId);
        // 회원에만 의존하는 조회는 공동제작 잠금 전에 한다. 오류 순서는 바꾸지 않도록 예외는 원래 위치에서 던진다.
        Long cardId = null;
        RuntimeException paymentMethodError = null;
        try {
            cardId = validatePaymentMethod(member, request);
        } catch (CustomException | InvalidInputException e) {
            paymentMethodError = e;
        }
        Long addressId = addresses.findFirstByMemberIdAndDefaultAddressTrueOrderByIdAsc(memberId)
                .filter(address -> member.getCountryCode().equals(address.getCountryCode()))
                .map(MemberAddress::getId).orElse(null);
        Project project = projects.findLockedByIdAndStatusIn(projectId, ProjectStatus.VISIBLE_CONTENT)
                .orElseThrow(() -> new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        paymentLifecycle.advance(project, now);
        if (tickets.findFirstByMemberIdAndProjectIdAndStatusInOrderByIdDesc(
                memberId, projectId, ParticipationStatus.ACTIVE).isPresent()) {
            throw new CustomException(ParticipationErrorCode.ALREADY_PARTICIPATING);
        }

        int quantity = request.quantity();
        boolean waiting = validateProject(project, quantity, now);
        ProjectCountry country = destination(projectId, member.getCountryCode());
        if (!waiting && (long) project.getCurrentQuantity() + quantity > Integer.MAX_VALUE) {
            throw new CustomException(ParticipationErrorCode.QUANTITY_LIMIT);
        }
        if (paymentMethodError != null) {
            throw paymentMethodError;
        }
        BoardingPricing pricing = BoardingPricing.calculate(project, country, quantity);
        Integer nextTier = pricing.quantityToNextTier(country, quantity);
        Integer boardingNumber = waiting ? null : tickets.lastBoardingNumber(projectId) + 1;
        Integer waitingNumber = waiting ? tickets.lastWaitingNumber(projectId, country.getCountryCode()) + 1 : null;
        Participation ticket = tickets.save(Participation.create(project, memberId, country.getCountryCode(),
                quantity, request.paymentMethodType(), cardId, addressId, pricing.estimate(),
                boardingNumber, waitingNumber, now));

        if (!waiting) {
            project.adjustBoardedQuantity(quantity);
            country.adjustBoarding(quantity, 1);
        } else {
            paymentLifecycle.advance(project, now);
        }
        return new BoardingResponse(ticket.getId(), ticket.getType(), ticket.getStatus(),
                ticket.visibleBoardingNumber(), ticket.visibleWaitingNumber(), projectId, project.getTitle(), project.getArtist().getArtistName(),
                country.getCountryCode(), quantity, now, pricing.estimate().totalAmount(), nextTier,
                exchangeRates.display(pricing.estimate().totalAmount(), member.getDisplayCurrency()));
    }

    private ProjectCountry destination(long projectId, String countryCode) {
        ProjectCountry country = countries.findByProjectIdAndCountryCode(projectId, countryCode)
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.COUNTRY_UNAVAILABLE));
        if (country.getShippingTiers().isEmpty()) {
            throw new CustomException(ParticipationErrorCode.BOARDING_UNAVAILABLE);
        }
        return country;
    }

    private static boolean validateProject(Project project, int quantity, LocalDateTime now) {
        Integer limit = project.getMaxQuantityPerPerson();
        if (limit != null && quantity > limit) {
            throw new CustomException(ParticipationErrorCode.QUANTITY_LIMIT);
        }
        if (project.isAcceptingWaitlist(now)) {
            return true;
        }
        if (project.getStatus() != ProjectStatus.RECRUITING || now.isBefore(project.getFundingStartAt())
                || !now.isBefore(project.getFundingEndAt())) {
            throw new CustomException(ParticipationErrorCode.BOARDING_UNAVAILABLE);
        }
        return false;
    }

    private Long validatePaymentMethod(Member member, BoardingRequest request) {
        if (request.paymentMethodType() == PaymentMethodType.CARD) {
            if (request.cardId() != null && !cards.existsByIdAndMemberIdAndDeletedAtIsNull(request.cardId(), member.getId())) {
                throw new CustomException(ParticipationErrorCode.PAYMENT_METHOD_NOT_FOUND);
            }
            return request.cardId();
        }
        if (request.cardId() != null) {
            throw new InvalidInputException("cardId: USDC 탑승에 사용할 수 없습니다.");
        }
        if (!USDC_COUNTRIES.contains(member.getCountryCode())) {
            throw new CustomException(ParticipationErrorCode.USDC_UNAVAILABLE);
        }
        wallets.findByMemberId(member.getId())
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.PAYMENT_METHOD_NOT_FOUND));
        return null;
    }
}
