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
    @ColumnDefault("CURRENT_TIMESTAMP")
    private LocalDateTime createdAt;
    @Column(nullable = false)
    @ColumnDefault("CURRENT_TIMESTAMP")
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

    public void expire(LocalDateTime now) {
        if (!hasBeenPaid()) {
            status = Status.EXPIRED;
            updatedAt = now;
        }
    }

    public boolean hasBeenPaid() {
        return paidAt != null || status == Status.PAID || status == Status.REFUNDED;
    }
}
