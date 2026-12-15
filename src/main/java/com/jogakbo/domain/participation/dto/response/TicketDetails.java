package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.global.common.PriceDisplay;
import io.swagger.v3.oas.annotations.media.Schema;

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
                            DisplayAmounts displayAmounts,
                            @Schema(description = "이 공동제작에 연결된 작가의 최신 공개 게시물. 없으면 null") ProjectUpdate latestProjectUpdate,
                            @Schema(description = "이 공동제작의 탑승 인원. 뱃표 상태와 상관없이 채우며 share.participantCount 와 같습니다") long participantCount) {
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
public record ProjectSummary(Long projectId, String title, String thumbnailUrl, Long artistId, String artistName,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "TAKEN_DOWN이면 결제 진입을 차단하고 프로젝트 상세의 실제 refundStatus를 확인합니다.")
                                 com.jogakbo.domain.project.entity.ProjectStatus status,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "공동제작 전체 목표 금액 대비 모인 금액 비율(%)", example = "104") long achievementRate,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "공동제작 전체 모인 금액(원)", example = "374400") long fundedAmount,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "공동제작 목표 금액(원)", example = "360000") long goalAmount, PriceDisplay displayFundedAmount, PriceDisplay displayGoalAmount) {}
    public record TimelineStep(Step step, LocalDate date, boolean current) {}
    public enum Step { BOARDED, GOAL_REACHED, PAYMENT, PRODUCTION, DEPARTED, SHIPPED, ARRIVED_AT_HUB, LOCAL_DELIVERY }
    public record PaymentProgress(long participantCount, long paidCount, LocalDateTime paymentDeadline) {}
    public record Destination(String hubName, String addressSummary) {}
    public record Amounts(Long itemAmount, Long bundleShippingFee, Integer shippingTierQuantity, Integer domesticShippingFee,
                          Long dutiesAndTaxes, Long totalAmount, Integer totalAmountUsd) {}
    public record Payment(Long paymentId, PaymentMethodType method, LocalDateTime paidAt) {}
    @Schema(description = "국가 물류센터까지의 국제 발송 정보. 현지 배송이나 집 배송 완료를 의미하지 않습니다")
    public record Delivery(String carrier, String trackingNumber,
                           @Schema(description = "저장 링크 우선. 생략된 EMS는 공식 번호 조회 링크 자동 생성, 미지원 업체는 null") String trackingUrl,
                           LocalDateTime shippedAt, LocalDateTime receivedAt,
                           @Schema(description = "국제 발송 구간 식별자. 항상 INTERNATIONAL", allowableValues = "INTERNATIONAL") String leg,
                           @Schema(description = "현지 개별 배송 공급 계약이 없어 null. 국제 송장을 재사용하지 않습니다", nullable = true) Shipment localDelivery,
                           @Schema(description = "물류센터 도착 이벤트를 수집하지 않으므로 null", nullable = true) LocalDateTime arrivedAtHub) {}
    public record Shipment(String carrier, String trackingNumber, String trackingUrl, LocalDateTime shippedAt) {}
    @TranslationView(type="POST",id="postId",fields={"content"})
public record ProjectUpdate(Long postId, String content, List<String> imageUrls, LocalDateTime createdAt) {}
    public record Closure(Participation.ClosureReason reason, LocalDateTime closedAt, Integer refundAmount,
                          PriceDisplay displayRefundAmount) {}
    public record Share(LocalDateTime departedAt, long participantCount) {}
}
