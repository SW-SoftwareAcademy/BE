package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.PaymentMethodType;

import java.time.LocalDateTime;

public record TicketPaymentDetails(Long participationId, Integer boardingNumber, ProjectSummary project,
                                   String countryCode, int quantity, Long paymentId,
                                   ParticipationPayment.Status paymentStatus, LocalDateTime paymentDeadline,
                                   Amounts amounts, Method method, TicketDetails.Destination destination,
                                   Failure lastFailure, PgPayment pgPayment, LocalDateTime paidAt, CardCharge charge,
                                   DisplayAmounts displayAmounts) {
    public record ProjectSummary(Long projectId, String title, String artistName,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "TAKEN_DOWN이면 결제창을 열 수 없습니다. 과거 결제 내역 조회는 유지합니다.")
                                 com.jogakbo.domain.project.entity.ProjectStatus status) {}
    public record Amounts(int unitPrice, int itemAmount, int bundleShippingFee, Integer shippingTierQuantity,
                          int domesticShippingFee, int dutiesAndTaxes, int totalAmount, Integer totalAmountUsd,
                          String totalAmountUsdc, Long quotedTotalAmount) {}
    public record Method(PaymentMethodType type, Card card, String usdcBalance) {}
    public record Card(Long cardId, String brand, String last4) {}
    public record Failure(LocalDateTime failedAt, String failureCode, String failureMessage, LocalDateTime nextRetryAt) {}
    public record PgPayment(String pgPaymentId, String orderName, int totalAmount, String currency) {}
}
