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
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.jogakbo.domain.participation.entity.ParticipationStatus.BOARDING;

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
    private final TicketPaymentOpening paymentOpening;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BoardingQuote quote(Long memberId, long projectId, int quantity) {
        Member member = members.findFan(memberId);
        Project project = projects.findByIdAndStatusIn(projectId, ProjectStatus.VISIBLE_CONTENT)
                .orElseThrow(() -> new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND));
        boolean waiting = validateProject(project, quantity, LocalDateTime.now());
        ProjectCountry country = destination(projectId, member.getCountryCode());
        long waitingCount = waiting ? tickets.countByProjectIdAndStatus(projectId, WAITING) : 0;
        Integer nextNumber = waiting ? tickets.lastWaitingNumber(projectId) + 1 : null;
        return BoardingPricing.calculate(project, country, quantity)
                .response(project, country, quantity, waiting, waitingCount, nextNumber);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BoardingResponse board(Long memberId, long projectId, BoardingRequest request) {
        Member member = members.lockFan(memberId);
        Project project = projects.findLockedByIdAndStatusIn(projectId, ProjectStatus.VISIBLE_CONTENT)
                .orElseThrow(() -> new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND));
        if (tickets.findFirstByMemberIdAndProjectIdAndStatusInOrderByIdDesc(
                memberId, projectId, ParticipationStatus.ACTIVE).isPresent()) {
            throw new CustomException(ParticipationErrorCode.ALREADY_PARTICIPATING);
        }

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        int quantity = request.quantity();
        boolean waiting = validateProject(project, quantity, now);
        ProjectCountry country = destination(projectId, member.getCountryCode());
        if (!waiting && (long) project.getCurrentQuantity() + quantity > Integer.MAX_VALUE) {
            throw new CustomException(ParticipationErrorCode.QUANTITY_LIMIT);
        }
        Long cardId = validatePaymentMethod(member, request);
        Long addressId = addresses.findFirstByMemberIdAndDefaultAddressTrueOrderByIdAsc(memberId)
                .filter(address -> country.getCountryCode().equals(address.getCountryCode()))
                .map(MemberAddress::getId).orElse(null);
        BoardingPricing pricing = BoardingPricing.calculate(project, country, quantity);
        Integer nextTier = pricing.quantityToNextTier(country, quantity);
        Integer boardingNumber = waiting ? null : tickets.lastBoardingNumber(projectId) + 1;
        Integer waitingNumber = waiting ? tickets.lastWaitingNumber(projectId) + 1 : null;
        Participation ticket = tickets.save(Participation.create(project, memberId, country.getCountryCode(),
                quantity, request.paymentMethodType(), cardId, addressId, pricing.estimate(),
                boardingNumber, waitingNumber, now));

        if (!waiting) {
            project.adjustBoardedQuantity(quantity);
            country.adjustBoarding(quantity, 1);
            if (project.getCurrentQuantity() >= project.getGoalQuantity()) {
                project.openPayment(now);
                openPayments(project);
            }
        }
        return new BoardingResponse(ticket.getId(), ticket.getType(), waiting ? WAITING : BOARDING,
                boardingNumber, waitingNumber, projectId, project.getTitle(), project.getArtist().getArtistName(),
                country.getCountryCode(), quantity, now, pricing.estimate().totalAmount(), nextTier);
    }

    private void openPayments(Project project) {
        Map<String, ProjectCountry> byCountry = countries.findAllByProjectIdOrderByCountryCode(project.getId()).stream()
                .collect(Collectors.toMap(ProjectCountry::getCountryCode, Function.identity()));
        for (Participation ticket : tickets.findByProjectIdAndStatus(project.getId(), BOARDING)) {
            ticket.openPayment();
            paymentOpening.open(ticket, byCountry.get(ticket.getCountryCode()), project.getPaymentDeadline());
        }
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
            if (request.cardId() == null) {
                throw new InvalidInputException("cardId: 카드 결제 시 필수입니다.");
            }
            if (!cards.existsByIdAndMemberIdAndDeletedAtIsNull(request.cardId(), member.getId())) {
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
