package com.jogakbo.domain.participation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.dto.response.CardCharge;
import com.jogakbo.domain.participation.dto.response.CardCheckout;
import com.jogakbo.domain.participation.dto.response.CardCheckoutLocale;
import com.jogakbo.domain.participation.dto.response.PaymentReceipt;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository.CardCheckoutReference;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.common.ExchangeRates;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.EnumSet;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.jogakbo.domain.participation.service.CardCheckoutPolicy.deadline;
import static com.jogakbo.domain.participation.service.CardCheckoutPolicy.payable;

@Service
public class CardCheckoutService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CardCheckoutService.class);
    private static final String PAYMENT_PREFIX = "jogakbocard";
    private static final Pattern CARD_LAST_FOUR = Pattern.compile("[0-9]{4}$");
    private final com.jogakbo.domain.common.repository.OperationAuditLogRepository auditLogs;
    private final MemberAccess members;
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;
    private final ProjectRepository projects;
    private final PaymentLifecycleService lifecycle;
    private final PortOneCheckoutClient portOne;
    private final ExchangeRates exchangeRates;
    private final TransactionTemplate transactions;

    CardCheckoutService(MemberAccess members, ParticipationRepository tickets, ParticipationPaymentRepository payments,
                        ProjectRepository projects, PaymentLifecycleService lifecycle, PortOneCheckoutClient portOne,
                        ExchangeRates exchangeRates, PlatformTransactionManager transactionManager, com.jogakbo.domain.common.repository.OperationAuditLogRepository auditLogs) {
        this.auditLogs = auditLogs;
        this.members = members;
        this.tickets = tickets;
        this.payments = payments;
        this.projects = projects;
        this.lifecycle = lifecycle;
        this.portOne = portOne;
        this.exchangeRates = exchangeRates;
        transactions = new TransactionTemplate(transactionManager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public CardCheckout start(Long memberId, long participationId) {
        CardCheckout checkout = Objects.requireNonNull(transactions.execute(status -> prepare(memberId, participationId)));
        var pg = checkout.pgPayment();
        portOne.register(pg.paymentId(), pg.totalAmount(), pg.currency());
        return checkout;
    }

    public CardCheckout.PgPayment registerSandbox(String orderId, String sandboxChannelKey) {
        if (sandboxChannelKey.isBlank() || !sandboxChannelKey.equals(portOne.channelKey())) {
            throw new CustomException(ParticipationErrorCode.CARD_PROVIDER_UNAVAILABLE);
        }
        portOne.requireConfigured();
        var request = new CardCheckout.PgPayment(portOne.storeId(), sandboxChannelKey, orderId,
                "Jogakbo SDK Demo", 100, "USD", CardCheckoutLocale.EN_US);
        portOne.register(request.paymentId(), request.totalAmount(), request.currency());
        return request;
    }

    public CardCheckout.Result complete(Long memberId, long paymentId) {
        members.findUser(memberId);
        var reference = payments.findCardCheckoutReference(paymentId)
                .filter(value -> value.getMemberId() == memberId && isCardCheckout(value.getPgPaymentId()))
                .orElseThrow(CardCheckoutService::missingPayment);
        return synchronize(reference, false);
    }

    public PaymentReceipt receipt(Long memberId, long paymentId) {
        members.findUser(memberId);
        var row = payments.findCardReceipt(paymentId, memberId).orElseThrow(CardCheckoutService::missingPayment);
        ParticipationPayment payment = row.getPayment();
        JsonNode method = receiptMethod(payment);
        JsonNode card = method.path("card");
        var lastFour = CARD_LAST_FOUR.matcher(card.path("number").asText("").strip());
        return new PaymentReceipt(payment.getId(), payment.getStatus(), row.getParticipationId(),
                new PaymentReceipt.Project(row.getProjectId(), payment.getCheckoutOrderName() == null
                        ? row.getProjectTitle() : payment.getCheckoutOrderName()), row.getCountryCode(), row.getQuantity(),
                new PaymentReceipt.Amounts(payment.getUnitPrice(), payment.getItemAmount(), payment.getBundleShippingFee(),
                        payment.getShippingTierQuantity(), payment.getDomesticShippingFee(), payment.getDutiesAndTaxes(),
                        payment.getTotalAmount(), null),
                CardCharge.from(payment),
                new PaymentReceipt.Method(payment.getPaymentMethodType(), receiptText(card.path("brand")),
                        lastFour.find() ? lastFour.group() : null),
                payment.getPaidAt(), receiptText(method.path("approvalNumber")));
    }

    /** Recheck a held seat without initiating a charge or a cancellation. */
    public boolean recoverApprovedPayment(long paymentId) {
        var reference = payments.findCardCheckoutReference(paymentId)
                .filter(value -> isCardCheckout(value.getPgPaymentId()) && value.getPaidAt() == null);
        if (reference.isEmpty()) return false;
        var ref = reference.get();
        portOne.requireConfigured();
        JsonNode gateway = portOne.lookup(ref.getPgPaymentId()).orElse(null);
        if (gateway == null || !"PAID".equals(gateway.path("status").asText())) return false;
        return Boolean.TRUE.equals(transactions.execute(status -> {
            Project project = lockProject(ref.getProjectId());
            Participation ticket = ownedTicket(ref.getParticipationId(), ref.getMemberId());
            ParticipationPayment payment = payment(ticket.getId());
            LocalDateTime now = LocalDateTime.now();
            LocalDateTime paidAt = paymentTime(gateway, "paidAt");
            if (!ref.getPgPaymentId().equals(payment.getPgPaymentId()) || payment.hasBeenPaid()
                    || !ParticipationPayment.CARD_APPROVAL_REVIEW.equals(payment.getLastFailureCode())
                    || !payable(ticket, project) || !matchesCardOrder(gateway, payment)
                    || !matchesAmount(gateway, payment)
                    || ("USD".equals(payment.checkoutCurrency()) && !sameMinorAmount(gateway.path("amount").path("paid"), payment))
                    || paidAt == null || paidAt.isAfter(now) || paidAt.isBefore(payment.getCreatedAt())
                    || !paidAt.isBefore(deadline(project, payment))) return false;
            payment.recordCardApproval(paidAt, now);
            lifecycle.advance(project, now);
            return true;
        }));
    }

    /** 관리자 조회도 영수증과 동일한 검증된 PG 원본의 마스킹 요약만 사용한다. */
    public PaymentReceipt.Method adminReceiptCard(Long adminId, ParticipationPayment payment) {
        members.findAdmin(adminId);
        JsonNode card = receiptMethod(payment).path("card");
        var lastFour = CARD_LAST_FOUR.matcher(card.path("number").asText("").strip());
        return new PaymentReceipt.Method(payment.getPaymentMethodType(), receiptText(card.path("brand")),
                lastFour.find() ? lastFour.group() : null);
    }

    private JsonNode receiptMethod(ParticipationPayment payment) {
        String pgPaymentId = payment.getPgPaymentId();
        if (!isCardCheckout(pgPaymentId)) {
            return MissingNode.getInstance();
        }
        return portOne.lookupForReceipt(pgPaymentId)
                .filter(gateway -> {
                    String status = gateway.path("status").asText();
                    return ("PAID".equals(status) || "CANCELLED".equals(status))
                            && matchesCardOrder(gateway, payment) && matchesAmount(gateway, payment);
                })
                .map(gateway -> gateway.path("method"))
                .orElse(MissingNode.getInstance());
    }

    private static String receiptText(JsonNode value) {
        String text = value.asText("").strip();
        return value.isTextual() && !text.isEmpty() ? text : null;
    }

    /** 환불 처리 후 PG 상태를 다시 읽어 전액 취소가 확인되면 REFUNDED로 기록한다. */
    void synchronizeRefund(String pgPaymentId) {
        synchronizeWebhook(pgPaymentId, true);
    }

    static boolean refundableCardOrder(String pgPaymentId) {
        return isCardCheckout(pgPaymentId);
    }

    void synchronizeWebhook(String pgPaymentId, boolean cancellationWebhook) {
        if (isCardCheckout(pgPaymentId)) {
            payments.findCardCheckoutReference(pgPaymentId).ifPresent(reference -> synchronize(reference, cancellationWebhook));
        }
    }

    private CardCheckout prepare(Long memberId, long participationId) {
        var member = members.findUser(memberId);
        long projectId = tickets.findOwnedProjectId(participationId, memberId)
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.NOT_FOUND));
        Project project = lockProject(projectId);
        Participation ticket = ownedTicket(participationId, memberId);
        ParticipationPayment payment = payment(participationId);
        LocalDateTime now = LocalDateTime.now();
        if (!CardCheckoutPolicy.canPay(ticket, payment, now)) {
            throw new CustomException(ParticipationErrorCode.CARD_CHECKOUT_UNAVAILABLE);
        }
        portOne.requireConfigured();
        requireCheckoutChannel(payment);
        if (payment.getPgPaymentId() == null) {
            int cents = exchangeRates.usd(payment.getTotalAmount()).map(amount -> amount.movePointRight(2))
                    .filter(amount -> amount.signum() > 0 && amount.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) <= 0)
                    .orElseThrow(() -> new CustomException(ParticipationErrorCode.CARD_CHARGE_UNAVAILABLE))
                    .intValueExact();
            payment.assignCheckout(PAYMENT_PREFIX + UUID.randomUUID().toString().replace("-", ""), "USD", cents, now);
            payment.snapshotCheckout(portOne.storeId(), portOne.channelKey(), project.getTitle());
        }
        return new CardCheckout(payment.getId(), deadline(project, payment), new CardCheckout.PgPayment(
                portOne.storeId(), portOne.channelKey(), payment.getPgPaymentId(),
                payment.getCheckoutOrderName() == null ? project.getTitle() : payment.getCheckoutOrderName(),
                payment.checkoutAmountMinor(), payment.checkoutCurrency(), CardCheckoutLocale.forCountry(member.getCountryCode())));
    }

    private CardCheckout.Result synchronize(CardCheckoutReference reference, boolean cancellationWebhook) {
        CardCheckout.State storedState = confirmedState(reference.getPaymentStatus(), reference.getPaidAt());
        if (storedState == CardCheckout.State.REFUNDED || (storedState == CardCheckout.State.PAID && !cancellationWebhook)) {
            return new CardCheckout.Result(reference.getPaymentId(), reference.getParticipationId(), storedState, reference.getPaidAt());
        }
        portOne.requireConfigured();
        JsonNode gateway = portOne.lookup(reference.getPgPaymentId()).orElse(null);
        Reconciliation reconciliation = Objects.requireNonNull(
                transactions.execute(status -> reconcile(reference, gateway, cancellationWebhook)));
        if (reconciliation.cancelInvalidApproval()) {
            portOne.cancelInvalidApproval(reference.getPgPaymentId());
        }
        return reconciliation.result();
    }

    private Reconciliation reconcile(CardCheckoutReference reference, JsonNode gateway, boolean cancellationWebhook) {
        Project project = lockProject(reference.getProjectId());
        Participation ticket = ownedTicket(reference.getParticipationId(), reference.getMemberId());
        ParticipationPayment payment = payment(ticket.getId());
        if (!reference.getPgPaymentId().equals(payment.getPgPaymentId())) {
            throw missingPayment();
        }
        LocalDateTime now = LocalDateTime.now();
        String remoteStatus = gateway == null ? "" : gateway.path("status").asText();
        boolean cancelled = "CANCELLED".equals(remoteStatus) && matchesOrder(gateway, payment)
                && matchesAmount(gateway, payment) && sameMinorAmount(gateway.path("amount").path("cancelled"), payment)
                && paymentTime(gateway, "cancelledAt") != null
                && !paymentTime(gateway, "cancelledAt").isAfter(now)
                && !paymentTime(gateway, "cancelledAt").isBefore(payment.getCreatedAt());
        CardCheckout.State storedState = confirmedState(payment.getStatus(), payment.getPaidAt());
        if (storedState != null) {
            if (storedState == CardCheckout.State.PAID && cancellationWebhook && cancelled && matchesAmount(gateway, payment)) {
                JsonNode amount = gateway.path("amount").path("cancelled");
                LocalDateTime cancelledAt = paymentTime(gateway, "cancelledAt");
                if (sameMinorAmount(amount, payment) && cancelledAt != null && !cancelledAt.isBefore(payment.getPaidAt())) {
                    payment.recordCardRefund(amount.intValue(), cancelledAt, now);
                    return outcome(payment, CardCheckout.State.REFUNDED);
                }
            }
            return outcome(payment, storedState);
        }
        if (cancelled) {
            LocalDateTime paidAt = paymentTime(gateway, "paidAt");
            LocalDateTime cancelledAt = paymentTime(gateway, "cancelledAt");
            // A full cancellation can be delivered before the approval event. Keep the actual receipt
            // without allocating a seat or counting an already refunded payment toward the goal.
            if (!ParticipationPayment.CARD_CANCELLATION_PENDING.equals(payment.getLastFailureCode())
                    && !ParticipationPayment.CARD_APPROVAL_CANCELLED.equals(payment.getLastFailureCode())
                    && paidAt != null && !paidAt.isBefore(payment.getCreatedAt())
                    && paidAt.isBefore(deadline(project, payment)) && !paidAt.isAfter(cancelledAt)) {
                payment.recordCardApproval(paidAt, now);
                payment.recordCardRefund(payment.checkoutAmountMinor(), cancelledAt, now);
                return outcome(payment, CardCheckout.State.REFUNDED);
            }
            payment.recordInvalidApprovalCancellation(now);
            return outcome(payment, CardCheckout.State.CANCELLED);
        }
        if ("CANCELLED".equals(remoteStatus)) {
            review(payment, gateway, now);
            return outcome(payment, CardCheckout.State.REVIEW_REQUIRED);
        }
        if (ParticipationPayment.CARD_APPROVAL_CANCELLED.equals(payment.getLastFailureCode())) {
            return outcome(payment, CardCheckout.State.CANCELLED);
        }
        if (ParticipationPayment.CARD_CANCELLATION_PENDING.equals(payment.getLastFailureCode())) {
            return new Reconciliation(result(payment, CardCheckout.State.REVIEW_REQUIRED),
                    "PAID".equals(remoteStatus) && matchesCardOrder(gateway, payment));
        }
        if ("PAID".equals(remoteStatus)) {
            LocalDateTime paidAt = paymentTime(gateway, "paidAt");
            if (!matchesCardOrder(gateway, payment) || paidAt == null || paidAt.isAfter(now) || paidAt.isBefore(payment.getCreatedAt())) {
                review(payment, gateway, now);
                return outcome(payment, CardCheckout.State.REVIEW_REQUIRED);
            }
            boolean approvalAmountMatches = matchesAmount(gateway, payment)
                    && (!"USD".equals(payment.checkoutCurrency()) || sameMinorAmount(gateway.path("amount").path("paid"), payment));
            boolean validApproval = approvalAmountMatches && paidAt.isBefore(deadline(project, payment));
            if (validApproval && ticket.getStatus() == ParticipationStatus.EXPIRED) {
                // Expiry can release the seat for a different fan.
                review(payment, gateway, now);
                return outcome(payment, CardCheckout.State.REVIEW_REQUIRED);
            }
            if (!validApproval || !payable(ticket, project)) {
                payment.requestInvalidApprovalCancellation(now);
                return new Reconciliation(result(payment, CardCheckout.State.REVIEW_REQUIRED), true);
            }
            payment.recordCardApproval(paidAt, now);
            lifecycle.advance(project, now);
            return outcome(payment, CardCheckout.State.PAID);
        }
        if (ParticipationPayment.CARD_APPROVAL_REVIEW.equals(payment.getLastFailureCode())) {
            return outcome(payment, CardCheckout.State.REVIEW_REQUIRED);
        }
        if (!payable(ticket, project) || !now.isBefore(deadline(project, payment))) {
            return outcome(payment, CardCheckout.State.EXPIRED);
        }
        if ("FAILED".equals(remoteStatus)) {
            payment.recordCardFailure(now);
            return outcome(payment, CardCheckout.State.FAILED);
        }
        return outcome(payment, CardCheckout.State.WAITING);
    }

    private void review(ParticipationPayment payment, JsonNode gateway, LocalDateTime now) {
        String reason;
        var paidAt = gateway == null ? null : paymentTime(gateway, "paidAt");
        if (gateway == null) reason = "PG_PAYMENT_NOT_FOUND";
        else if (!matchesOrder(gateway, payment)) reason = "ORDER_STORE_OR_CHANNEL_MISMATCH";
        else if (!"PaymentMethodCard".equals(gateway.path("method").path("type").asText())) reason = "METHOD_MISMATCH";
        else if (!matchesAmount(gateway, payment)) reason = "CURRENCY_OR_AMOUNT_MISMATCH";
        else if (paidAt == null) reason = "PAID_AT_MISSING";
        else if (paidAt.isAfter(now)) reason = "PAID_AT_IN_FUTURE";
        else if (paidAt.isBefore(payment.getCreatedAt())) reason = "PAID_AT_BEFORE_ORDER";
        else reason = "CANCELLED_OR_SEAT_REVIEW";
        log.warn("Card approval review paymentId={} reason={} paidAtAheadSeconds={}", payment.getId(), reason,
                paidAt == null ? null : java.time.Duration.between(now, paidAt).getSeconds());
        payment.recordCardApprovalForReview(now);
    }

    /**
     * Administrator confirmation uses the same PG checks as the fan completion endpoint, including its
     * automatic cancellation of an approval that is invalid for this order.
     */
    public CardCheckout.Result adminRecheck(Long adminId, long paymentId) {
        members.findAdmin(adminId);
        var reference = payments.findCardCheckoutReference(paymentId)
                .filter(value -> isCardCheckout(value.getPgPaymentId())).orElseThrow(CardCheckoutService::missingPayment);
        var result = synchronize(reference, true);
        auditAdmin(adminId, paymentId, "CARD_APPROVAL_RECHECKED", "카드 승인 재확인", null, result.paymentStatus().name());
        return result;
    }

    /**
     * Only unconfirmed approvals may be cancelled here. Paid refunds use the refund workflow. An approval that
     * would be confirmed by a re-check is refused so a valid payment is not cancelled by mistake.
     */
    public CardCheckout.Result adminCancelApproval(Long adminId, long paymentId, String reason) {
        members.findAdmin(adminId);
        var reference = payments.findCardCheckoutReference(paymentId)
                .filter(value -> isCardCheckout(value.getPgPaymentId())).orElseThrow(CardCheckoutService::missingPayment);
        portOne.requireConfigured();
        JsonNode gateway = portOne.lookup(reference.getPgPaymentId()).orElse(null);
        Boolean cancel = transactions.execute(status -> {
            Project project = lockProject(reference.getProjectId());
            Participation ticket = ownedTicket(reference.getParticipationId(), reference.getMemberId());
            var payment = payment(reference.getParticipationId());
            if (!reference.getPgPaymentId().equals(payment.getPgPaymentId()) || payment.hasBeenPaid()) throw adminConflict();
            if (ParticipationPayment.CARD_APPROVAL_CANCELLED.equals(payment.getLastFailureCode())) return false;
            if (!payment.isCardApprovalPending() || gateway == null || !matchesCardOrder(gateway, payment)
                    || !matchesAmount(gateway, payment)) throw adminConflict();
            if ("CANCELLED".equals(gateway.path("status").asText())) return false;
            if (!"PAID".equals(gateway.path("status").asText())
                    || !sameMinorAmount(gateway.path("amount").path("paid"), payment)) throw adminConflict();
            LocalDateTime now = LocalDateTime.now();
            if (ParticipationPayment.CARD_APPROVAL_REVIEW.equals(payment.getLastFailureCode())
                    && approvalWouldBeConfirmed(gateway, payment, ticket, project, now)) {
                throw new CustomException(ParticipationErrorCode.CARD_APPROVAL_CONFIRMABLE);
            }
            String before = String.valueOf(payment.getLastFailureCode());
            payment.requestInvalidApprovalCancellation(now);
            // The intent is stored with the state change: the provider call below can fail after this commits.
            var admin = members.findAdmin(adminId);
            auditLogs.save(com.jogakbo.domain.common.entity.OperationAuditLog.operation("PAYMENT",
                    "CARD_APPROVAL_CANCELLATION_REQUESTED", "PAYMENT", paymentId, "카드 결제 " + paymentId, adminId,
                    admin.getNickname(), "카드 승인 취소 요청", reason, java.util.Map.<String, Object>of("lastFailureCode", before),
                    java.util.Map.<String, Object>of("lastFailureCode", ParticipationPayment.CARD_CANCELLATION_PENDING), null, null));
            return true;
        });
        // Same provider idempotency key as automatic invalid-approval cancellation.
        if (Boolean.TRUE.equals(cancel)) portOne.cancelInvalidApproval(reference.getPgPaymentId());
        var result = synchronize(reference, true);
        auditAdmin(adminId, paymentId, "CARD_APPROVAL_CANCELLATION_CHECKED", "카드 승인 취소 확인", reason, result.paymentStatus().name());
        return result;
    }

    /** Mirrors the conditions under which reconcile() would confirm this PG approval as PAID. */
    private boolean approvalWouldBeConfirmed(JsonNode gateway, ParticipationPayment payment, Participation ticket,
                                             Project project, LocalDateTime now) {
        LocalDateTime paidAt = paymentTime(gateway, "paidAt");
        boolean amountMatches = matchesAmount(gateway, payment)
                && (!"USD".equals(payment.checkoutCurrency()) || sameMinorAmount(gateway.path("amount").path("paid"), payment));
        return paidAt != null && !paidAt.isAfter(now) && !paidAt.isBefore(payment.getCreatedAt()) && amountMatches
                && paidAt.isBefore(deadline(project, payment)) && ticket.getStatus() != ParticipationStatus.EXPIRED
                && payable(ticket, project);
    }

    private void auditAdmin(Long adminId, long paymentId, String action, String summary, String reason, String result) {
        transactions.executeWithoutResult(status -> {
            var admin = members.findAdmin(adminId);
            auditLogs.save(com.jogakbo.domain.common.entity.OperationAuditLog.operation("PAYMENT", action, "PAYMENT", paymentId,
                    "카드 결제 " + paymentId, adminId, admin.getNickname(), summary, reason, java.util.Map.of(),
                    java.util.Map.of("checkoutState", result), null, null));
        });
    }

    private static CustomException adminConflict() {
        return new CustomException(ParticipationErrorCode.CARD_CHECKOUT_UNAVAILABLE);
    }

    private boolean matchesOrder(JsonNode gateway, ParticipationPayment payment) {
        return payment.getPgPaymentId().equals(gateway.path("id").asText())
                && (payment.getCheckoutStoreId() == null ? portOne.storeId() : payment.getCheckoutStoreId())
                    .equals(gateway.path("storeId").asText())
                && (payment.getCheckoutChannelKey() == null ? portOne.channelKey() : payment.getCheckoutChannelKey())
                    .equals(gateway.path("channel").path("key").asText());
    }

    private void requireCheckoutChannel(ParticipationPayment payment) {
        if ((payment.getCheckoutStoreId() != null && !portOne.storeId().equals(payment.getCheckoutStoreId()))
                || (payment.getCheckoutChannelKey() != null && !portOne.channelKey().equals(payment.getCheckoutChannelKey()))) {
            throw new CustomException(ParticipationErrorCode.CARD_PROVIDER_UNAVAILABLE);
        }
    }

    private boolean matchesCardOrder(JsonNode gateway, ParticipationPayment payment) {
        return matchesOrder(gateway, payment) && "PaymentMethodCard".equals(gateway.path("method").path("type").asText());
    }

    private static boolean matchesAmount(JsonNode gateway, ParticipationPayment payment) {
        return payment.checkoutCurrency().equals(gateway.path("currency").asText())
                && sameMinorAmount(gateway.path("amount").path("total"), payment);
    }

    private static boolean sameMinorAmount(JsonNode amount, ParticipationPayment payment) {
        return amount.isIntegralNumber() && amount.canConvertToInt() && payment.checkoutAmountMinor() == amount.intValue();
    }

    private static LocalDateTime paymentTime(JsonNode gateway, String field) {
        try {
            return LocalDateTime.ofInstant(Instant.parse(gateway.path(field).asText()), ZoneId.systemDefault());
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private Project lockProject(long id) {
        return projects.findLockedByIdAndStatusIn(id, EnumSet.allOf(ProjectStatus.class))
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.NOT_FOUND));
    }

    private Participation ownedTicket(long id, long memberId) {
        return tickets.findByIdAndMemberId(id, memberId)
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.NOT_FOUND));
    }

    private ParticipationPayment payment(long participationId) {
        return payments.findByParticipationId(participationId).orElseThrow(CardCheckoutService::missingPayment);
    }

    private static CustomException missingPayment() {
        return new CustomException(ParticipationErrorCode.PAYMENT_NOT_FOUND);
    }

    private static boolean isCardCheckout(String value) {
        return value != null && value.startsWith(PAYMENT_PREFIX);
    }

    private static CardCheckout.State confirmedState(ParticipationPayment.Status status, LocalDateTime paidAt) {
        if (status == ParticipationPayment.Status.REFUNDED) {
            return CardCheckout.State.REFUNDED;
        }
        return status == ParticipationPayment.Status.PAID || paidAt != null ? CardCheckout.State.PAID : null;
    }

    private static CardCheckout.Result result(ParticipationPayment payment, CardCheckout.State state) {
        return new CardCheckout.Result(payment.getId(), payment.getParticipationId(), state, payment.getPaidAt());
    }

    private static Reconciliation outcome(ParticipationPayment payment, CardCheckout.State state) {
        return new Reconciliation(result(payment, state), false);
    }

    private record Reconciliation(CardCheckout.Result result, boolean cancelInvalidApproval) {}
}
