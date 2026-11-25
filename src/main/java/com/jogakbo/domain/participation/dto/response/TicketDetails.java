package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.global.common.PriceDisplay;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.entity.PaymentMethodType;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record TicketDetails(Long participationId, Participation.Type type, ParticipationStatus status,
                            Integer boardingNumber, Integer waitingNumber, ProjectSummary project,
                            String countryCode, int quantity, LocalDateTime boardedAt, List<TimelineStep> timeline,
                            PaymentProgress paymentProgress, Destination destination, Amounts amounts, Payment payment,
                            Delivery delivery, Closure closure, Share share, TicketDisplayState displayState,
                            DisplayAmounts displayAmounts) {
    public record ProjectSummary(Long projectId, String title, String thumbnailUrl, Long artistId, String artistName,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "TAKEN_DOWN이면 결제 진입을 차단하고 프로젝트 상세의 실제 refundStatus를 확인합니다.")
                                 com.jogakbo.domain.project.entity.ProjectStatus status) {}
    public record TimelineStep(Step step, LocalDate date, boolean current) {}
    public enum Step { BOARDED, GOAL_REACHED, PAYMENT, DEPARTED, PRODUCTION, SHIPPED, ARRIVED_AT_HUB, LOCAL_DELIVERY }
    public record PaymentProgress(long participantCount, long paidCount, LocalDateTime paymentDeadline) {}
    public record Destination(String hubName, String addressSummary) {}
    public record Amounts(Long itemAmount, Long bundleShippingFee, Integer shippingTierQuantity, Integer domesticShippingFee,
                          Long dutiesAndTaxes, Long totalAmount, Integer totalAmountUsd) {}
    public record Payment(Long paymentId, PaymentMethodType method, LocalDateTime paidAt) {}
    public record Delivery(String carrier, String trackingNumber, String trackingUrl,
                           LocalDateTime shippedAt, LocalDateTime receivedAt) {}
    public record Closure(Participation.ClosureReason reason, LocalDateTime closedAt, Integer refundAmount,
                          PriceDisplay displayRefundAmount) {}
    public record Share(LocalDateTime departedAt, long participantCount) {}
}
