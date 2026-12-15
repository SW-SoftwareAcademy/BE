package com.jogakbo.domain.participation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.common.entity.OperationAuditLog;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.dto.request.RefundRequests;
import com.jogakbo.domain.participation.dto.response.TicketRefund;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.PaymentRefund;
import com.jogakbo.domain.participation.entity.PaymentRefundOperation;
import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.participation.repository.PaymentRefundRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.settlement.service.PayoutAccountCipher;
import com.jogakbo.global.common.IdempotencyKeys;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 자동 카드 환불이 실패한 건의 계좌이체 환불(B19, Figma G2a 1048:66023).
 * 관리자 계좌 입력 요청 → 팬 계좌 제출 → 관리자 이체 완료 기록. 잠금 순서: 관리자 → 공동제작 → 환불 건.
 */
@Service
@RequiredArgsConstructor
public class PaymentRefundOperationService {
    static final String ACCOUNT_SCOPE = "refund";
    private static final Set<PaymentRefund.Status> REQUESTABLE =
            Set.of(PaymentRefund.Status.ACTION_REQUIRED, PaymentRefund.Status.INTEGRATION_PENDING);

    private final com.jogakbo.global.common.ExchangeRates exchangeRates;
    private final MemberAccess access;
    private final PaymentRefundRepository refunds;
    private final ParticipationPaymentRepository payments;
    private final ParticipationRepository tickets;
    private final PaymentRefundService refundService;
    private final PayoutAccountCipher cipher;
    private final ObjectMapper json;
    private final EntityManager em;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> requestAccount(Long adminId, Long paymentId, String key, RefundRequests.AccountRequest input) {
        Member admin = access.lockAdmin(adminId);
        String hash = requiredKey(key);
        String fingerprint = IdempotencyKeys.fingerprint(json, "REFUND_ACCOUNT_REQUEST", paymentId, input);
        var replay = replay(adminId, hash, fingerprint);
        if (replay != null) return replay;
        PaymentRefund refund = lockForPayment(paymentId);
        if (refund.getVersion() != input.expectedVersion() || !REQUESTABLE.contains(refund.status())) throw conflict();
        LocalDateTime now = LocalDateTime.now();
        String before = refund.getStatus();
        refund.requestAccount(adminId, now);
        Long notificationId = refundService.notifyFan(refund, "ACCOUNT_REQUEST");
        refundService.refreshProject(refund.getProjectId());
        em.flush();
        var audit = audit(admin, refund, "REFUND_ACCOUNT_REQUESTED", "환불 계좌 입력 요청", null, before,
                Map.of("inApp", notificationId == null ? "SKIPPED" : "STORED"));
        var result = map("paymentId", paymentId, "refundId", refund.getId(), "status", refund.getStatus(),
                "accountRequestedAt", refund.getAccountRequestedAt(), "notificationId", notificationId,
                "target", map("type", "PARTICIPATION", "id", refund.getParticipationId()),
                "auditLogId", audit.getId(), "version", refund.getVersion());
        return store(adminId, refund, "ACCOUNT_REQUEST", hash, fingerprint, result, now);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> confirmBankRefund(Long adminId, Long paymentId, String key, RefundRequests.BankRefund input) {
        Member admin = access.lockAdmin(adminId);
        String hash = requiredKey(key);
        String fingerprint = IdempotencyKeys.fingerprint(json, "BANK_REFUND", paymentId, input);
        var replay = replay(adminId, hash, fingerprint);
        if (replay != null) return replay;
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime transferredAt = input.transferredAt() == null ? now : input.transferredAt();
        if (transferredAt.isAfter(now)) throw new InvalidInputException("transferredAt: 미래 시각은 입력할 수 없습니다.");
        PaymentRefund refund = lockForPayment(paymentId);
        if (refund.getVersion() != input.expectedVersion() || refund.status() != PaymentRefund.Status.ACCOUNT_SUBMITTED) throw conflict();
        ParticipationPayment payment = java.util.Optional.ofNullable(em.find(ParticipationPayment.class, paymentId)).orElseThrow(PaymentRefundOperationService::notFound);
        if (payment.getStatus() != ParticipationPayment.Status.PAID) throw conflict();
        String memo = input.memo() == null || input.memo().isBlank() ? null : input.memo().strip();
        String before = refund.getStatus();
        refund.completeByBank(adminId, transferredAt, memo, now);
        payment.recordBankRefund(transferredAt, now);
        Long notificationId = refundService.notifyFan(refund, "BANK_COMPLETED");
        refundService.refreshProject(refund.getProjectId());
        em.flush();
        var audit = audit(admin, refund, "BANK_REFUND_CONFIRMED", "계좌이체 환불 완료", memo, before,
                Map.of("inApp", notificationId == null ? "SKIPPED" : "STORED"));
        var result = map("paymentId", paymentId, "refundId", refund.getId(), "status", refund.getStatus(),
                "paymentStatus", payment.getStatus(), "completionMethod", refund.getCompletionMethod(),
                "refundedAmount", refund.getAmountKrw(), "transferredAt", transferredAt, "accountMasked", refund.accountMasked(),
                "auditLogId", audit.getId(), "version", refund.getVersion());
        return store(adminId, refund, "BANK_REFUND", hash, fingerprint, result, now);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TicketRefund submitAccount(Long memberId, long participationId, RefundRequests.AccountSubmission input) {
        access.findUser(memberId);
        Participation ticket = tickets.findByIdAndMemberId(participationId, memberId)
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.NOT_FOUND));
        em.find(Project.class, ticket.getProject().getId(), LockModeType.PESSIMISTIC_WRITE);
        PaymentRefund refund = refunds.findByParticipationId(ticket.getId())
                .flatMap(found -> refunds.findLocked(found.getId())).orElseThrow(PaymentRefundOperationService::notFound);
        if (refund.getVersion() != input.expectedVersion() || (refund.status() != PaymentRefund.Status.ACCOUNT_REQUESTED
                && refund.status() != PaymentRefund.Status.ACCOUNT_SUBMITTED)) throw conflict();
        String number = input.accountNumber().replaceAll("[\\s-]", "");
        if (!number.matches("[0-9]{8,20}")) throw new InvalidInputException("accountNumber: 숫자 8~20자리를 입력해 주세요.");
        var encrypted = cipher.encrypt(ACCOUNT_SCOPE, refund.getId(), number);
        refund.submitAccount(input.bankName().strip(), encrypted.ciphertext(), encrypted.iv(), encrypted.keyId(),
                number.substring(number.length() - 4), input.holderName().strip(), LocalDateTime.now());
        refundService.refreshProject(refund.getProjectId());
        em.flush();
        return TicketRefund.from(refund, exchangeRates.displayQuote(access.findUser(memberId).getDisplayCurrency()));
    }

    private PaymentRefund lockForPayment(Long paymentId) {
        ParticipationPayment payment = java.util.Optional.ofNullable(em.find(ParticipationPayment.class, paymentId)).orElseThrow(PaymentRefundOperationService::notFound);
        Participation ticket = em.find(Participation.class, payment.getParticipationId());
        em.find(Project.class, ticket.getProject().getId(), LockModeType.PESSIMISTIC_WRITE);
        return refunds.findLockedByPaymentId(paymentId).orElseThrow(PaymentRefundOperationService::notFound);
    }

    private OperationAuditLog audit(Member admin, PaymentRefund refund, String action, String summary, String reason, String before,
                                    Map<String, Object> delivery) {
        var log = OperationAuditLog.operation("PAYMENT", action, "PAYMENT", refund.getPaymentId(), "결제 " + refund.getPaymentId(),
                admin.getId(), admin.getNickname(), summary, reason, map("refundStatus", before),
                map("refundStatus", refund.getStatus(), "accountMasked", refund.accountMasked()), delivery,
                map("refundId", refund.getId(), "projectId", refund.getProjectId(), "amount", refund.getAmountKrw()));
        em.persist(log);
        return log;
    }

    private static String requiredKey(String key) {
        if (key == null || key.isBlank()) throw new InvalidInputException("Idempotency-Key: 필수입니다.");
        String hash = IdempotencyKeys.hashKey(key);
        if (hash == null) throw new InvalidInputException("Idempotency-Key: 형식을 확인해 주세요.");
        return hash;
    }

    private Map<String, Object> replay(Long actorId, String hash, String fingerprint) {
        var prior = em.createQuery("select o from PaymentRefundOperation o where o.actorId = :actor and o.keyHash = :key",
                        PaymentRefundOperation.class)
                .setParameter("actor", actorId).setParameter("key", hash).getResultStream().findFirst();
        if (prior.isEmpty()) return null;
        if (!prior.get().getFingerprint().equals(fingerprint)) throw conflict();
        return prior.get().getResponse();
    }

    private Map<String, Object> store(Long actorId, PaymentRefund refund, String action, String hash, String fingerprint,
                                      Map<String, Object> result, LocalDateTime now) {
        @SuppressWarnings("unchecked") Map<String, Object> persisted = json.convertValue(result, Map.class);
        em.persist(new PaymentRefundOperation(refund.getId(), actorId, action, hash, fingerprint, persisted, now));
        return result;
    }

    private static CustomException notFound() {
        return new CustomException(ParticipationErrorCode.REFUND_NOT_FOUND);
    }

    private static CustomException conflict() {
        return new CustomException(ParticipationErrorCode.REFUND_CONFLICT);
    }

    static Map<String, Object> map(Object... pairs) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }
}
