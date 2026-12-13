package com.jogakbo.domain.participation.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Entity

@Table(name = "payments")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ParticipationPayment {
    public enum Status { WAITING, ACTION_REQUIRED, FAILED, PAID, EXPIRED, REFUNDED }
    public static final String CARD_APPROVAL_REVIEW = "CARD_APPROVAL_REVIEW";
    public static final String CARD_CANCELLATION_PENDING = "CARD_CANCELLATION_PENDING";
    public static final String CARD_APPROVAL_CANCELLED = "CARD_APPROVAL_CANCELLED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, unique = true)
    private Long participationId;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private PaymentMethodType paymentMethodType;
    private Long cardId;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3, nullable = false)
    private String currency;
    private int unitPrice;
    private int itemAmount;
    private int bundleShippingFee;
    private Integer shippingTierQuantity;
    private int domesticShippingFee;
    private int dutiesAndTaxes;
    private int totalAmount;
    @Column(precision = 18, scale = 6)
    private BigDecimal totalAmountUsdc;
    @Column(nullable = false)
    private LocalDateTime paymentDeadline;
    @Column(length = 100)
    private String pgPaymentId;
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 3)
    private String chargeCurrency;
    private Integer chargeAmountMinor;
    @Column(length = 100)
    private String checkoutStoreId;
    @Column(length = 100)
    private String checkoutChannelKey;
    @Column(length = 255)
    private String checkoutOrderName;
    @Column(length = 50)
    private String lastFailureCode;
    private LocalDateTime nextRetryAt;
    private LocalDateTime paidAt;
    private Integer refundedAmount;
    private LocalDateTime lastFailedAt;
    @Column(length = 255)
    private String lastFailureMessage;
    @ColumnDefault("0")
    private int retryCount;
    @Column(length = 100)
    private String txHash;
    private LocalDateTime refundedAt;
    @Column(nullable = false)
    @ColumnDefault("CURRENT_TIMESTAMP(6)")
    private LocalDateTime createdAt;
    @Column(nullable = false)
    @ColumnDefault("CURRENT_TIMESTAMP(6)")
    private LocalDateTime updatedAt;

    public static ParticipationPayment waiting(Participation ticket, Participation.Estimate amount, LocalDateTime deadline) {
        var payment = new ParticipationPayment();
        payment.participationId = ticket.getId();
        payment.paymentMethodType = ticket.getPaymentMethodType();
        payment.cardId = ticket.getCardId();
        payment.status = Status.WAITING;
        payment.currency = "KRW";
        payment.unitPrice = ticket.getProject().getUnitPrice();
        payment.itemAmount = Math.toIntExact(amount.itemAmount());
        payment.bundleShippingFee = Math.toIntExact(amount.bundleShippingFee());
        payment.shippingTierQuantity = amount.shippingTierQuantity();
        payment.domesticShippingFee = amount.domesticShippingFee();
        payment.dutiesAndTaxes = Math.toIntExact(amount.dutiesAndTaxes());
        payment.totalAmount = Math.toIntExact(amount.totalAmount());
        payment.paymentDeadline = deadline;
        payment.createdAt = LocalDateTime.now();
        payment.updatedAt = payment.createdAt;
        return payment;
    }

    public void extendDeadline(LocalDateTime deadline, LocalDateTime now) {
        if (deadline.isAfter(paymentDeadline)) {
            paymentDeadline = deadline;
            updatedAt = now;
        }
    }

    public void snapshotUsdc(BigDecimal amount) {
        if (totalAmountUsdc != null) return;
        BigDecimal fixed = amount.setScale(6, java.math.RoundingMode.UNNECESSARY);
        if (fixed.signum() <= 0 || fixed.precision() > 18) throw new IllegalArgumentException("Invalid USDC quote");
        totalAmountUsdc = fixed;
    }

    public void recordEscrowDeposit(String hash, LocalDateTime at, LocalDateTime now) {
        if (paymentMethodType != PaymentMethodType.USDC) throw new IllegalStateException("Not a USDC payment");
        recordCardApproval(at, now);
        txHash = hash;
    }

    public void recordEscrowRefund(LocalDateTime at, LocalDateTime now) {
        if (paymentMethodType != PaymentMethodType.USDC) throw new IllegalStateException("Not a USDC payment");
        status = Status.REFUNDED;refundedAt = at;updatedAt = now;
    }

    public void recordEscrowDepositForReview(String hash, LocalDateTime at, LocalDateTime now) {
        if (paymentMethodType != PaymentMethodType.USDC) throw new IllegalStateException("Not a USDC payment");
        status = Status.ACTION_REQUIRED;txHash=hash;paidAt=at;updatedAt=now;
        lastFailureCode="WEB3_DEPOSIT_REVIEW";
        lastFailureMessage="체인 예치 내역을 확인하고 있어요.";
    }

    public void expire(LocalDateTime now) {
        if (!hasBeenPaid()) {
            status = Status.EXPIRED;
            updatedAt = now;
        }
    }

    public boolean hasBeenPaid() {
        return paidAt != null || status == Status.PAID || status == Status.REFUNDED;
    }

    public boolean isCardApprovalPending() {
        return paymentMethodType == PaymentMethodType.CARD && !hasBeenPaid()
                && (CARD_APPROVAL_REVIEW.equals(lastFailureCode) || CARD_CANCELLATION_PENDING.equals(lastFailureCode));
    }

    public void assignCheckout(String paymentId, String chargeCurrency, int chargeAmountMinor, LocalDateTime now) {
        pgPaymentId = paymentId;
        this.chargeCurrency = chargeCurrency;
        this.chargeAmountMinor = chargeAmountMinor;
        updatedAt = now;
    }

    public String checkoutCurrency() {
        return chargeCurrency == null ? currency : chargeCurrency;
    }

    public void snapshotCheckout(String storeId, String channelKey, String orderName) {
        checkoutStoreId = storeId;
        checkoutChannelKey = channelKey;
        checkoutOrderName = orderName;
    }

    public int checkoutAmountMinor() {
        return chargeAmountMinor == null ? totalAmount : chargeAmountMinor;
    }

    public void recordCardApproval(LocalDateTime approvedAt, LocalDateTime now) {
        status = Status.PAID;
        paidAt = approvedAt;
        lastFailureCode = null;
        lastFailureMessage = null;
        lastFailedAt = null;
        nextRetryAt = null;
        updatedAt = now;
    }

    public void recordCardRefund(int amount, LocalDateTime cancelledAt, LocalDateTime now) {
        status = Status.REFUNDED;
        refundedAmount = amount;
        refundedAt = cancelledAt;
        updatedAt = now;
    }

    /** 카드 취소가 안 되어 계좌이체로 돌려준 경우. 카드 청구 취소액(refundedAmount)은 남기지 않는다. */
    public void recordBankRefund(LocalDateTime refundedAt, LocalDateTime now) {
        status = Status.REFUNDED;
        this.refundedAt = refundedAt;
        updatedAt = now;
    }

    public void recordCardApprovalForReview(LocalDateTime now) {
        if (!CARD_APPROVAL_REVIEW.equals(lastFailureCode)) {
            lastFailureCode = CARD_APPROVAL_REVIEW;
            lastFailureMessage = "카드 승인 내역을 확인하고 있어요.";
            lastFailedAt = now;
            updatedAt = now;
        }
    }

    public void recordCardFailure(LocalDateTime now) {
        if (status != Status.FAILED) {
            status = Status.FAILED;
            lastFailureCode = "CARD_PAYMENT_FAILED";
            lastFailureMessage = "카드 결제에 실패했어요. 결제 기한 안에 다시 시도해 주세요.";
            lastFailedAt = now;
            updatedAt = now;
        }
    }

    public void recordInvalidApprovalCancellation(LocalDateTime now) {
        if (!CARD_APPROVAL_CANCELLED.equals(lastFailureCode)) {
            lastFailureCode = CARD_APPROVAL_CANCELLED;
            lastFailureMessage = "카드 승인이 취소됐어요.";
            lastFailedAt = now;
            updatedAt = now;
        }
    }

    public void requestInvalidApprovalCancellation(LocalDateTime now) {
        if (!CARD_CANCELLATION_PENDING.equals(lastFailureCode)) {
            lastFailureCode = CARD_CANCELLATION_PENDING;
            lastFailureMessage = "카드 승인 취소 결과를 확인하고 있어요.";
            lastFailedAt = now;
            updatedAt = now;
        }
    }
}
