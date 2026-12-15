package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.member.entity.MemberAddress;
import com.jogakbo.domain.member.repository.MemberAddressRepository;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.dto.request.TicketListRequest;
import com.jogakbo.domain.participation.dto.response.CardCharge;
import com.jogakbo.domain.participation.dto.response.CardCheckoutLocale;
import com.jogakbo.domain.participation.dto.response.DisplayAmounts;
import com.jogakbo.domain.participation.dto.response.TicketDetails;
import com.jogakbo.domain.participation.dto.response.TicketDisplayState;
import com.jogakbo.domain.participation.dto.response.TicketDetails.Step;
import com.jogakbo.domain.participation.dto.response.TicketList;
import com.jogakbo.domain.participation.dto.response.TicketPaymentDetails;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.domain.participation.repository.ParticipationCardRepository;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.participation.repository.ParticipationWalletRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.project.service.ShipmentTrackingLinks;
import org.springframework.data.domain.PageRequest;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.common.ExchangeRates;
import com.jogakbo.global.common.ExchangeRates.DisplayQuote;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.jogakbo.domain.participation.entity.ParticipationStatus.PAYMENT_PENDING;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TicketQueryService {
    private final MemberAccess members;
    private final UsdcQuoteBackfill usdcQuotes;
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;
    private final ParticipationCardRepository cards;
    private final ParticipationWalletRepository wallets;
    private final ProjectCountryRepository countries;
    private final MemberAddressRepository addresses;
    private final ExchangeRates exchangeRates;
    private final ArtistPostRepository posts;
    private final com.jogakbo.domain.participation.repository.PaymentRefundRepository refunds;
    private final com.jogakbo.domain.web3.service.EscrowOrderRegistry escrowOrders;

    public TicketList list(Long memberId, TicketListRequest request) {
        var quote = exchangeRates.displayQuote(members.findUser(memberId).getDisplayCurrency());
        var now = LocalDateTime.now();
        var page = tickets.findTicketPage(memberId, request.statuses(), request.departed(), now, request.page());
        List<Participation> pending = request.active() ? tickets.findByMemberIdAndStatus(memberId, PAYMENT_PENDING)
                : List.of();
        Map<Long, ParticipationPayment> paymentRecords = paymentRecords(page.getContent(), pending);
        Map<Long, Progress> progressByProject = progressByProject(page.getContent());
        var items = page.getContent().stream()
                .map(ticket -> listItem(ticket, paymentRecords.get(ticket.getId()), progressByProject, quote, now)).toList();
        return new TicketList(counts(memberId, request, now), pendingPayment(pending, paymentRecords, now), items, PageInfo.from(page));
    }

    public TicketDetails detail(Long memberId, long id) {
        var quote = exchangeRates.displayQuote(members.findUser(memberId).getDisplayCurrency());
        Participation ticket = ownedTicket(memberId, id);
        Project project = ticket.getProject();
        ParticipationPayment payment = payments.findByParticipationId(id).orElse(null);
        List<ProjectCountry> destinations = countries.findAllByProjectIdOrderByCountryCode(project.getId());
        ProjectCountry country = destinations.stream().filter(row -> row.getCountryCode().equals(ticket.getCountryCode()))
                .findFirst().orElse(null);
        long participantCount = destinations.stream().mapToLong(ProjectCountry::getParticipantCount).sum();
        var summary = new TicketDetails.ProjectSummary(project.getId(), project.getTitle(), thumbnail(project),
                project.getArtist().getId(), project.getArtist().getArtistName(), project.getStatus(),
                project.getAchievementRate(), project.getFundedAmount(), project.getGoalAmount(),
                quote.price(project.getFundedAmount()), quote.price(project.getGoalAmount()));
        var now = LocalDateTime.now();
        var effectiveStatus = visibleStatus(ticket, payment, now);
        var progress = effectiveStatus == PAYMENT_PENDING && project.getStatus() != ProjectStatus.TAKEN_DOWN
                ? new TicketDetails.PaymentProgress(participantCount, paidCount(project), deadline(ticket, payment)) : null;
        var paid = payment != null && payment.getPaidAt() != null
                ? new TicketDetails.Payment(payment.getId(), payment.getPaymentMethodType(), payment.getPaidAt()) : null;
        Integer refundAmount = refund(payment);
        var refundDisplay = quote.price(refundAmount);
        var closure = ticket.getClosureReason() == null ? null
                : new TicketDetails.Closure(ticket.getClosureReason(), ticket.getClosedAt(), refundAmount, refundDisplay);
        if (effectiveStatus != ticket.getStatus()) {
            var reason = switch (effectiveStatus) {
                case EXPIRED -> Participation.ClosureReason.PAYMENT_EXPIRED;
                case WAITING_ENDED -> Participation.ClosureReason.WAITING_ENDED;
                default -> Participation.ClosureReason.RECRUIT_FAILED;
            };
            closure = new TicketDetails.Closure(reason, project.getFailureDecisionPendingAt() == null ? deadline(ticket, payment) : project.getFailureDecisionPendingAt(), refundAmount, refundDisplay);
        }
        var amounts = amounts(ticket, payment);
        var display = amounts == null ? null : new DisplayAmounts(quote.price(project.getUnitPrice()),
                quote.price(amounts.itemAmount()), quote.price(amounts.bundleShippingFee()), quote.price(amounts.domesticShippingFee()),
                quote.price(amounts.dutiesAndTaxes()), quote.price(amounts.totalAmount()), null);
        return new TicketDetails(id, ticket.getType(), effectiveStatus, ticket.visibleBoardingNumber(),
                ticket.visibleWaitingNumber(), summary, ticket.getCountryCode(), ticket.getQuantity(), ticket.getBoardedAt(),
                timeline(ticket, payment, country, now), progress, destination(ticket), amounts, paid,
                delivery(ticket, country), closure, new TicketDetails.Share(project.getDepartedAt(), participantCount),
                effectiveStatus == ParticipationStatus.EXPIRED ? TicketDisplayState.PAYMENT_EXPIRED : TicketDisplayState.from(ticket, payment), display, latestUpdate(project), participantCount);
    }

    public TicketPaymentDetails payment(Long memberId, long id) {
        var member = members.findUser(memberId);
        var quote = exchangeRates.displayQuote(member.getDisplayCurrency());
        Participation ticket = ownedTicket(memberId, id);
        if ((ticket.getStatus() == ParticipationStatus.CANCELLED && ticket.getClosureReason() != Participation.ClosureReason.ESCROW_REFUND)
                || ticket.getStatus() == ParticipationStatus.BOARDING
                || ticket.getStatus() == ParticipationStatus.WAITING) {
            throw new CustomException(ParticipationErrorCode.PAYMENT_NOT_FOUND);
        }
        ParticipationPayment payment = payments.findByParticipationId(id)
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.PAYMENT_NOT_FOUND));
        Project project = ticket.getProject();
        var summary = new TicketPaymentDetails.ProjectSummary(
                project.getId(), project.getTitle(), project.getArtist().getArtistName(), project.getStatus());
        BigDecimal usdc = payment.getTotalAmountUsdc();
        if (usdc == null && payment.getPaymentMethodType() == PaymentMethodType.USDC
                && (payment.getStatus() == ParticipationPayment.Status.WAITING
                || payment.getStatus() == ParticipationPayment.Status.ACTION_REQUIRED
                || payment.getStatus() == ParticipationPayment.Status.FAILED)) {
            usdc = usdcQuotes.fill(payment).orElse(null);
        }
        var amounts = new TicketPaymentDetails.Amounts(payment.getUnitPrice(), payment.getItemAmount(),
                payment.getBundleShippingFee(), payment.getShippingTierQuantity(), payment.getDomesticShippingFee(),
                payment.getDutiesAndTaxes(), payment.getTotalAmount(), usdc, decimal(usdc),
                ticket.getEstimatedAmount());
        var display = new DisplayAmounts(quote.price(amounts.unitPrice()), quote.price(amounts.itemAmount()),
                quote.price(amounts.bundleShippingFee()), quote.price(amounts.domesticShippingFee()),
                quote.price(amounts.dutiesAndTaxes()), quote.price(amounts.totalAmount()), quote.price(amounts.quotedTotalAmount()));
        boolean cardPayment = payment.getPaymentMethodType() == PaymentMethodType.CARD;
        var card = !cardPayment || payment.getCardId() == null ? null :
                cards.findByIdAndMemberId(payment.getCardId(), memberId)
                        .map(row -> new TicketPaymentDetails.Card(row.getId(), row.getBrand(), row.getLast4())).orElse(null);
        // 실제 Circle 지갑의 잔액은 DB 에서 갱신하지 않는다. 저장값(0)을 잔액처럼 보이지 않게 비운다.
        var balance = cardPayment ? null : wallets.findByMemberId(memberId)
                .filter(wallet -> !com.jogakbo.domain.web3.circle.CircleClient.BLOCKCHAIN.equals(wallet.getNetwork()))
                .map(wallet -> decimal(wallet.getBalanceUsdc())).orElse(null);
        var method = new TicketPaymentDetails.Method(payment.getPaymentMethodType(), card, balance);
        var failure = payment.getLastFailureCode() == null ? null : new TicketPaymentDetails.Failure(
                payment.getLastFailedAt(), payment.getLastFailureCode(), payment.getLastFailureMessage(), payment.getNextRetryAt());
        var charge = cardPayment && payment.getPgPaymentId() != null ? CardCharge.from(payment) : null;
        var pg = payment.getStatus() == ParticipationPayment.Status.ACTION_REQUIRED && charge != null
                && CardCheckoutPolicy.canPay(ticket, payment, LocalDateTime.now())
                && project.getStatus() != ProjectStatus.TAKEN_DOWN
                ? new TicketPaymentDetails.PgPayment(payment.getPgPaymentId(),
                        payment.getCheckoutOrderName() == null ? project.getTitle() : payment.getCheckoutOrderName(),
                        charge.amountMinor(), charge.currency(), CardCheckoutLocale.forCountry(member.getCountryCode())) : null;
        var escrow = cardPayment ? null : escrowOrders.terms(ticket);
        return new TicketPaymentDetails(id, ticket.visibleBoardingNumber(), summary, ticket.getCountryCode(),
                ticket.getQuantity(), payment.getId(), payment.getStatus(), CardCheckoutPolicy.deadline(project, payment),
                amounts, method, destination(ticket), failure, pg, payment.getPaidAt(), charge, display,
                CardCheckoutPolicy.state(ticket, payment, LocalDateTime.now()),
                CardCheckoutPolicy.canPay(ticket, payment, LocalDateTime.now()),
                com.jogakbo.domain.participation.dto.response.TicketRefund.from(refunds.findByPaymentId(payment.getId()).orElse(null), quote),
                escrow == null ? null : escrow.artistAddress(), escrow == null ? null : escrow.shipDeadline());
    }

    private Participation ownedTicket(Long memberId, long id) {
        return tickets.findByIdAndMemberId(id, memberId)
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.NOT_FOUND));
    }

    private Map<String, Long> counts(Long memberId, TicketListRequest request, LocalDateTime now) {
        var grouped = new EnumMap<TicketDisplayState, Long>(TicketDisplayState.class);
        for (var row : tickets.findTicketStatusRows(memberId, request.tabStatuses(), now)) {
            grouped.merge(TicketDisplayState.from(row.getStatus(), row.getDeparted() == 1), 1L, Long::sum);
        }

        long total = grouped.values().stream().mapToLong(Long::longValue).sum();
        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("total", total);
        var states = request.active() ? TicketDisplayState.ACTIVE : TicketDisplayState.PAST;
        states.forEach(state -> counts.put(state.name(), grouped.getOrDefault(state, 0L)));
        if (!request.active()) {
            counts.put("CANCELLED_OR_FAILED", total - counts.get("RECEIVED"));
        }
        return counts;
    }

    private Map<Long, ParticipationPayment> paymentRecords(List<Participation> page, List<Participation> pending) {
        List<Long> ids = Stream.concat(page.stream(), pending.stream()).map(Participation::getId).distinct().toList();
        return ids.isEmpty() ? Map.of() : payments.findByParticipationIdIn(ids).stream()
                .collect(Collectors.toMap(ParticipationPayment::getParticipationId, Function.identity()));
    }

    private static TicketList.PendingPayment pendingPayment(List<Participation> pending, Map<Long, ParticipationPayment> records,
                                                            LocalDateTime now) {
        var candidates = pending.stream().filter(ticket -> ticket.getProject().isAcceptingWaitlist(now)).map(ticket -> new PaymentDeadline(ticket.getId(),
                        deadline(ticket, records.get(ticket.getId()))))
                .filter(candidate -> candidate.at() != null && candidate.at().isAfter(now)).toList();
        return candidates.stream().min(Comparator.comparing(PaymentDeadline::at).thenComparing(PaymentDeadline::id))
                .map(first -> new TicketList.PendingPayment(candidates.size(), first.at(), first.id())).orElse(null);
    }

    private TicketList.Item listItem(Participation ticket, ParticipationPayment payment, Map<Long, Progress> progressByProject,
                                     DisplayQuote quote, LocalDateTime now) {
        Project project = ticket.getProject();
        ParticipationStatus status = visibleStatus(ticket, payment, now);
        boolean boarding = status == ParticipationStatus.BOARDING;
        var summary = new TicketList.ProjectSummary(project.getId(), project.getTitle(), thumbnail(project),
                project.getArtist().getArtistName(), project.getStatus(), project.getAchievementRate(),
                project.getFundedAmount(), project.getGoalAmount());
        var progress = status == ParticipationStatus.DEPARTURE_PENDING
                ? progressByProject.get(project.getId()) : null;
        Integer paymentAmount = status == PAYMENT_PENDING && payment != null ? payment.getTotalAmount() : null;
        Integer refundAmount = refund(payment);
        return new TicketList.Item(ticket.getId(), status, ticket.visibleBoardingNumber(), ticket.visibleWaitingNumber(),
                summary, ticket.getCountryCode(), ticket.getQuantity(),
                paymentAmount,
                status == PAYMENT_PENDING && project.getStatus() != ProjectStatus.TAKEN_DOWN ? deadline(ticket, payment) : null,
                boarding ? project.getCurrentQuantity() : null, boarding ? project.getGoalQuantity() : null,
                boarding ? project.getFundingEndAt() : null, progress == null ? null : progress.paid(),
                progress == null ? null : progress.total(), null,
                status != ticket.getStatus()
                        ? (project.getFailureDecisionPendingAt() == null ? deadline(ticket, payment) : project.getFailureDecisionPendingAt())
                        : ticket.getReceivedAt() == null ? ticket.getClosedAt() : ticket.getReceivedAt(),
                refundAmount, status == ParticipationStatus.EXPIRED ? TicketDisplayState.PAYMENT_EXPIRED : TicketDisplayState.from(ticket, payment), quote.price(paymentAmount), quote.price(refundAmount), ticket.getBoardedAt());
    }

    private Map<Long, Progress> progressByProject(List<Participation> page) {
        List<Long> projectIds = page.stream()
                .filter(ticket -> ticket.getStatus() == ParticipationStatus.DEPARTURE_PENDING)
                .map(ticket -> ticket.getProject().getId()).distinct().toList();
        if (projectIds.isEmpty()) {
            return Map.of();
        }

        var participantCounts = countries.findParticipantTotals(projectIds).stream().collect(Collectors.toMap(
                ProjectCountryRepository.ParticipantTotal::getProjectId,
                ProjectCountryRepository.ParticipantTotal::getParticipantCount));
        var paidCounts = payments.countInProjects(projectIds, ParticipationPayment.Status.PAID).stream()
                .collect(Collectors.toMap(ParticipationPaymentRepository.ProjectPaymentCount::getProjectId,
                        ParticipationPaymentRepository.ProjectPaymentCount::getPaidCount));
        return projectIds.stream().collect(Collectors.toMap(Function.identity(),
                id -> new Progress(paidCounts.getOrDefault(id, 0L), participantCounts.getOrDefault(id, 0L))));
    }

    private long paidCount(Project project) {
        return payments.countInProject(project.getId(), ParticipationPayment.Status.PAID);
    }

    private TicketDetails.Destination destination(Participation ticket) {
        if (ticket.getAddressId() == null) {
            return null;
        }
        return addresses.findByIdAndMemberId(ticket.getAddressId(), ticket.getMemberId())
                .filter(address -> ticket.getCountryCode().equals(address.getCountryCode()))
                .map(MemberAddress::getAddress).map(address -> new TicketDetails.Destination(null, address)).orElse(null);
    }

    private static TicketDetails.Amounts amounts(Participation ticket, ParticipationPayment payment) {
        if (payment != null) {
            return new TicketDetails.Amounts((long) payment.getItemAmount(), (long) payment.getBundleShippingFee(),
                    payment.getShippingTierQuantity(), payment.getDomesticShippingFee(),
                    (long) payment.getDutiesAndTaxes(), (long) payment.getTotalAmount(), null);
        }
        Participation.Estimate estimate = ticket.getEstimatedBreakdown();
        if (estimate == null) {
            return ticket.getEstimatedAmount() == null ? null : new TicketDetails.Amounts(
                    null, null, null, null, null, ticket.getEstimatedAmount(), null);
        }
        return new TicketDetails.Amounts(estimate.itemAmount(), estimate.bundleShippingFee(), estimate.shippingTierQuantity(),
                estimate.domesticShippingFee(), estimate.dutiesAndTaxes(), estimate.totalAmount(), null);
    }

    private static TicketDetails.Delivery delivery(Participation ticket, ProjectCountry country) {
        if (ticket.getStatus() != ParticipationStatus.SHIPPED && ticket.getStatus() != ParticipationStatus.RECEIVED) {
            return null;
        }
        return new TicketDetails.Delivery(country == null ? null : country.getCarrier(),
                country == null ? null : country.getTrackingNumber(),
                country == null ? null : ShipmentTrackingLinks.resolve(country.getCarrier(), country.getTrackingNumber(), country.getTrackingUrl()),
                country == null ? null : country.getShippedAt(), ticket.getReceivedAt(), "INTERNATIONAL", null, null);
    }

    private TicketDetails.ProjectUpdate latestUpdate(Project project) {
        if (project.getStatus() == com.jogakbo.domain.project.entity.ProjectStatus.TAKEN_DOWN) return null;
        return posts.findProjectUpdates(project.getArtist().getId(), project.getId(), PageRequest.of(0, 1)).stream()
                .findFirst().map(post -> new TicketDetails.ProjectUpdate(post.getId(), post.getContent(),
                        post.getImageUrls() == null ? List.of() : post.getImageUrls(), post.getCreatedAt())).orElse(null);
    }

    private static List<TicketDetails.TimelineStep> timeline(
            Participation ticket, ParticipationPayment payment, ProjectCountry country, LocalDateTime now) {
        Project project = ticket.getProject();
        Step current = switch (visibleStatus(ticket, payment, now)) {
            case BOARDING -> Step.BOARDED;
            case PAYMENT_PENDING -> Step.PAYMENT;
            case DEPARTURE_PENDING -> Step.PAYMENT;
            case PRODUCTION -> TicketDisplayState.from(ticket, payment) == TicketDisplayState.DEPARTED ? Step.DEPARTED : Step.PRODUCTION;
            case SHIPPED -> Step.SHIPPED;
            default -> null;
        };
        var dates = new EnumMap<Step, LocalDateTime>(Step.class);
        if (ticket.getType() == Participation.Type.BOARDING) {
            dates.put(Step.BOARDED, ticket.getPromotedAt() == null ? ticket.getBoardedAt() : ticket.getPromotedAt());
            dates.put(Step.GOAL_REACHED, project.getPaymentOpenedAt());
            dates.put(Step.PAYMENT, payment == null ? null : payment.getPaidAt());
            if (ticket.getStatus() == ParticipationStatus.PRODUCTION || ticket.getStatus() == ParticipationStatus.SHIPPED
                    || ticket.getStatus() == ParticipationStatus.RECEIVED) {
                dates.put(Step.DEPARTED, project.getDepartedAt());
                dates.put(Step.PRODUCTION, project.getProductionStartedAt());
                if (ticket.getStatus() == ParticipationStatus.SHIPPED || ticket.getStatus() == ParticipationStatus.RECEIVED) {
                    dates.put(Step.SHIPPED, country == null ? null : country.getShippedAt());
                }
            }
        }
        var steps = new java.util.ArrayList<>(Arrays.asList(Step.values()));
        // A fan can join or be promoted after payment has opened. Keep both actual
        // event dates and put the project milestone before the later boarding event.
        var boarded = dates.get(Step.BOARDED);
        var opened = dates.get(Step.GOAL_REACHED);
        if (boarded != null && opened != null && opened.isBefore(boarded)) {
            java.util.Collections.swap(steps, 0, 1);
        }
        return steps.stream().map(step -> {
            LocalDateTime date = dates.get(step);
            return new TicketDetails.TimelineStep(step, date == null ? null : date.toLocalDate(), step == current);
        }).toList();
    }

    /** Must select the same tickets as ParticipationRepository.VISIBLE_TICKET_STATUS for the same instant. */
    private static ParticipationStatus visibleStatus(Participation ticket, ParticipationPayment payment, LocalDateTime now) {
        var status = ticket.displaySourceStatus();
        if (status == PAYMENT_PENDING && payment != null && !payment.hasBeenPaid() && !payment.isCardApprovalPending()
                && !now.isBefore(deadline(ticket, payment))) return ParticipationStatus.EXPIRED;
        return status;
    }

    private static LocalDateTime deadline(Participation ticket, ParticipationPayment payment) {
        if (payment == null) return ticket.defaultPaymentDeadline();
        LocalDateTime overall = ticket.getProject().getPaymentDeadline();
        return overall != null && overall.isBefore(payment.getPaymentDeadline()) ? overall : payment.getPaymentDeadline();
    }

    private static Integer refund(ParticipationPayment payment) {
        return payment == null || !"KRW".equals(payment.checkoutCurrency()) ? null : payment.getRefundedAmount();
    }

    private static String thumbnail(Project project) {
        return project.getImageUrls().isEmpty() ? null : project.getImageUrls().getFirst();
    }

    private static String decimal(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    private record Progress(long paid, long total) {}
    private record PaymentDeadline(Long id, LocalDateTime at) {}
}
