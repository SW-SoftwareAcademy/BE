package com.jogakbo.domain.participation.dto.response;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import io.swagger.v3.oas.annotations.media.Schema;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import com.jogakbo.global.common.PageInfo;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 관리자 결제 조회의 응답 계약. 원장·PG 연동 대기 값은 null을 유지한다. */
public final class AdminPaymentResponses {
    private AdminPaymentResponses() {}
    public record Page(List<Item> content, PageInfo pageInfo, Map<String,Long> counts) {}
    public record Item(Long paymentId, String memberNickname, String projectTitle, PaymentMethodType method,
                       ParticipationPayment.Status paymentStatus, String refundStatus, int totalAmount,
                       LocalDateTime occurredAt, String paymentNumber, CardCheckout.State checkoutState, String lastFailureCode) {}
    public record Detail(Long paymentId, Long participationId, Long projectId, Long version, Member member,
                         PaymentMethodType method, ParticipationPayment.Status paymentStatus, String paymentNumber,
                         Amounts amounts, Charge charge, LocalDateTime paymentDeadline, Failure lastFailure,
                         List<Attempt> attempts, int retryCount, RefundView refund, Wallet wallet, Ledger ledger,
                         PaymentReceipt.Method card, Retry retry, LocalDateTime lastFanNotificationAt, Quote refundQuote,
                         String projectTitle, String countryCode, int quantity, CardCheckout.State checkoutState, String lastFailureCode, long projectVersion) {}
    public record Member(Long memberId, String nickname) {}
    public record Amounts(int itemAmount, int bundleShippingFee, int domesticShippingFee, int dutiesAndTaxes,
                          Integer paymentProcessingFee, int totalAmount) {}
    public record Charge(String currency, Long amountMinor) {}
    public record Failure(String code, String message, LocalDateTime occurredAt) {}
    public record Attempt(String type, String status, LocalDateTime occurredAt, String failureCode, String pgPaymentId) {}
    @JsonTypeInfo(use=JsonTypeInfo.Id.DEDUCTION, defaultImpl=EmptyRefund.class)
    @JsonSubTypes({@JsonSubTypes.Type(EmptyRefund.class), @JsonSubTypes.Type(Refund.class)})
    @Schema(oneOf={EmptyRefund.class, Refund.class})
    public sealed interface RefundView permits EmptyRefund, Refund {}
    public record EmptyRefund(String status, int refundedAmount, int remainingAmount, Long refundId) implements RefundView {}
    public record Refund(String status, int refundedAmount, int remainingAmount, Long refundId, String reason,
                         Integer attemptCount, Integer maxAttempts, LocalDateTime nextAttemptAt, Failure lastError,
                         LocalDateTime accountRequestedAt, RefundAccount account, String completionMethod,
                         LocalDateTime completedAt, List<String> allowedActions, Long version) implements RefundView {}
    public record RefundAccount(String bankName, String accountMasked, String holderName, LocalDateTime submittedAt) {}
    public record Wallet(boolean available, String addressMasked) {}
    public record Ledger(String txHash, String network, Integer confirmations, Long blockNumber, LocalDateTime occurredAt,
                         String transactionType, String amountUsdc, String status, String explorerUrl) {}
    public record Retry(int remainingCount, LocalDateTime nextScheduledAt, boolean manualRetryAllowed) {}
    public record Quote(boolean available, String unavailableReason, String quoteId, Long amountKrw,
                        String amountUsdc, String rateKrwPerUsdc, String walletAddressMasked) {}
    public record Target(String type, Long id) {}
    public record AccountRequested(Long paymentId, Long refundId, String status, LocalDateTime accountRequestedAt,
                                   Long notificationId, Target target, Long auditLogId, long version) {}
    public record BankRefundConfirmed(Long paymentId, Long refundId, String status, ParticipationPayment.Status paymentStatus,
                                      String completionMethod, long refundedAmount, LocalDateTime transferredAt,
                                      String accountMasked, Long auditLogId, long version) {}
}
