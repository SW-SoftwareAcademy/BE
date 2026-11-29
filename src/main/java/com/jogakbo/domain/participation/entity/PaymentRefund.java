package com.jogakbo.domain.participation.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 결제 한 건의 환불 진행. 결제 행(payments.status)에는 PAID·REFUNDED만 남기고 시도·실패·계좌이체 단계는 여기서 관리한다.
 * 상태는 문자열로 저장한다. 운영 DB의 enum CHECK 제약이 새 상태값을 막지 않도록 하기 위해서다.
 */
@Getter
@Entity
@Table(name = "payment_refunds", uniqueConstraints = @UniqueConstraint(name = "uk_payment_refunds_payment", columnNames = "payment_id"),
        indexes = {@Index(name = "idx_payment_refunds_due", columnList = "status,next_attempt_at"),
                @Index(name = "idx_payment_refunds_project", columnList = "project_id")})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentRefund {
    public static final int MAX_CARD_ATTEMPTS = 3;

    /** PENDING 자동 카드 취소 대기, ACTION_REQUIRED 자동 취소 3회 실패 등 관리자 처리 필요,
     * ACCOUNT_REQUESTED 팬에게 계좌 입력 요청, ACCOUNT_SUBMITTED 팬 계좌 제출(관리자 이체 대기),
     * COMPLETED 환불 완료, INTEGRATION_PENDING USDC 대체 환불 연동 대기. */
    public enum Status { PENDING, ACTION_REQUIRED, ACCOUNT_REQUESTED, ACCOUNT_SUBMITTED, COMPLETED, INTEGRATION_PENDING }
    public enum Reason { TAKEDOWN, PAYMENT_INCOMPLETE, ESCROW_REFUND }
    public enum CompletionMethod { CARD_CANCEL, BANK_TRANSFER, USDC_ESCROW }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "payment_id", nullable = false)
    private Long paymentId;
    @Column(nullable = false)
    private Long participationId;
    @Column(name = "project_id", nullable = false)
    private Long projectId;
    @Column(nullable = false)
    private Long memberId;
    @Column(nullable = false, length = 30)
    private String reason;
    @Column(nullable = false, length = 10)
    private String paymentMethodType;
    @Column(nullable = false, length = 30)
    private String status;
    @Column(nullable = false)
    private int amountKrw;
    @Column(length = 3)
    private String chargeCurrency;
    private Integer chargeAmountMinor;
    @Column(nullable = false)
    private int attemptCount;
    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;
    private LocalDateTime lastAttemptAt;
    @Column(length = 50)
    private String lastErrorCode;
    @Column(length = 255)
    private String lastErrorMessage;
    private LocalDateTime accountRequestedAt;
    private Long accountRequestedBy;
    @Column(length = 30)
    private String bankName;
    @Column(length = 128)
    private String accountNumberCiphertext;
    @Column(length = 32)
    private String accountNumberIv;
    @Column(length = 20)
    private String encryptionKeyId;
    @Column(length = 4)
    private String accountLast4;
    @Column(length = 30)
    private String holderName;
    private LocalDateTime accountSubmittedAt;
    @Column(length = 20)
    private String completionMethod;
    private LocalDateTime completedAt;
    private Long completedBy;
    @Column(length = 500)
    private String completionMemo;
    @Version
    private long version;
    @Column(nullable = false)
    private LocalDateTime createdAt;
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    public static PaymentRefund open(ParticipationPayment payment, Participation ticket, Reason reason, LocalDateTime now) {
        var refund = new PaymentRefund();
        refund.paymentId = payment.getId();
        refund.participationId = ticket.getId();
        refund.projectId = ticket.getProject().getId();
        refund.memberId = ticket.getMemberId();
        refund.reason = reason.name();
        refund.paymentMethodType = payment.getPaymentMethodType().name();
        refund.amountKrw = payment.getTotalAmount();
        refund.chargeCurrency = payment.getChargeCurrency();
        refund.chargeAmountMinor = payment.getChargeAmountMinor();
        boolean card = payment.getPaymentMethodType() == PaymentMethodType.CARD;
        refund.status = (card ? Status.PENDING : Status.INTEGRATION_PENDING).name();
        refund.nextAttemptAt = card ? now : null;
        refund.createdAt = now;
        refund.updatedAt = now;
        return refund;
    }

    public Status status() { return Status.valueOf(status); }

    /** 처리 중 다른 실행이 같은 건을 다시 잡지 않도록 짧게 점유한다. */
    public void claim(LocalDateTime now, LocalDateTime leaseUntil) {
        lastAttemptAt = now;
        nextAttemptAt = leaseUntil;
        updatedAt = now;
    }

    public void completeByCard(LocalDateTime now) {
        status = Status.COMPLETED.name();
        completionMethod = CompletionMethod.CARD_CANCEL.name();
        completedAt = now;
        nextAttemptAt = null;
        lastErrorCode = null;
        lastErrorMessage = null;
        updatedAt = now;
    }

    public void completeByEscrow(LocalDateTime at, LocalDateTime now) {
        if (!"USDC".equals(paymentMethodType)) throw new IllegalStateException("Not a USDC refund");
        status=Status.COMPLETED.name();completionMethod=CompletionMethod.USDC_ESCROW.name();
        completedAt=at;nextAttemptAt=null;lastErrorCode=null;lastErrorMessage=null;updatedAt=now;
    }

    /** 실패를 기록한다. 3회째이거나 다시 시도해도 소용없는 실패면 관리자 처리로 넘긴다. */
    public void recordFailure(String code, String message, boolean retryable, LocalDateTime now) {
        attemptCount++;
        lastErrorCode = code;
        lastErrorMessage = message;
        updatedAt = now;
        if (!retryable || attemptCount >= MAX_CARD_ATTEMPTS) {
            status = Status.ACTION_REQUIRED.name();
            nextAttemptAt = null;
        } else {
            status = Status.PENDING.name();
            nextAttemptAt = now.plusMinutes(attemptCount == 1 ? 5 : 30);
        }
    }

    public void requestAccount(Long adminId, LocalDateTime now) {
        status = Status.ACCOUNT_REQUESTED.name();
        accountRequestedAt = now;
        accountRequestedBy = adminId;
        updatedAt = now;
    }

    public void submitAccount(String bankName, String ciphertext, String iv, String keyId, String last4, String holderName,
                              LocalDateTime now) {
        status = Status.ACCOUNT_SUBMITTED.name();
        this.bankName = bankName;
        accountNumberCiphertext = ciphertext;
        accountNumberIv = iv;
        encryptionKeyId = keyId;
        accountLast4 = last4;
        this.holderName = holderName;
        accountSubmittedAt = now;
        updatedAt = now;
    }

    public void completeByBank(Long adminId, LocalDateTime transferredAt, String memo, LocalDateTime now) {
        status = Status.COMPLETED.name();
        completionMethod = CompletionMethod.BANK_TRANSFER.name();
        completedAt = transferredAt;
        completedBy = adminId;
        completionMemo = memo;
        nextAttemptAt = null;
        updatedAt = now;
    }

    public String accountMasked() {
        return accountLast4 == null ? null : "****" + accountLast4;
    }

    public boolean needsAdmin() {
        return status() == Status.ACTION_REQUIRED || status() == Status.ACCOUNT_SUBMITTED;
    }
}
