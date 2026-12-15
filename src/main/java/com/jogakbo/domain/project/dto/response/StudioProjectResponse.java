package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.global.common.PageInfo;
import com.jogakbo.global.common.PageResponse;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class StudioProjectResponse {
    private StudioProjectResponse() {}

    @Schema(name = "StudioProjectSearch")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Search(List<Item> content, PageInfo pageInfo, Map<String, Long> counts, Map<String, Long> chipCounts) {}

    @Schema(name = "StudioProjectItem")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @TranslationView(type="PROJECT_SURVEY",id="id",fields={"title"})
    public record Item(@Schema(example = "PROJECT") String type, @Schema(example = "21") Long id,
                       @Schema(example = "달토끼 아크릴 키링") String title, @Schema(example = "KEYRING") String goodsType,
                       @Schema(example = "PAYMENT") ProjectStatus status, @Schema(example = "PAYMENT_COMPLETE") String displayState,
                       long fundedAmount, long goalAmount, long participantCount, long paidCount,
                       LocalDateTime paymentDeadline, boolean shipmentPending, String thumbnailUrl,
                       Long artistId, String artistName, Long achievementRate, LocalDate expectedShippingDate,
                       @Schema(description="주의 사유", allowableValues={"SHIPPING_DELAY","GOAL_NOT_REACHED","PAYMENT_INCOMPLETE","PAYMENT_INCOMPLETE_RISK"})
                       List<String> attentionReasons, LocalDateTime surveyDeadline,
                       @Schema(description = "수요조사 응답 인원", example = "31") Long respondentCount,
                       @Schema(description = "수요조사 희망 수량 합계", example = "54") Long requestedQuantity,
                       @Schema(description = "모집 마감 시각. 카드의 마감 D-n 표시에 씁니다. 수요조사는 surveyDeadline을 봅니다",
                               example = "2026-12-20T23:59:00") LocalDateTime fundingEndAt,
                       @Schema(description = "모집·결제 미달로 작가의 연장/실패 결정이 필요한지") boolean decisionRequired) {}

    @Schema(name = "StudioProjectDetail")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
    public record Detail(@Schema(example = "21") Long projectId, @Schema(example = "PRODUCTION") ProjectStatus status,
                         @Schema(example = "3") long version, @Schema(example = "달토끼 아크릴 키링") String title,
                         @Schema(example = "12000") int unitPrice, @Schema(example = "360000") long goalAmount,
                         @Schema(example = "30") int currentQuantity, @Schema(example = "13") long participantCount,
                         @Schema(example = "13") long paidCount, long pendingCount,
                         long waitingCount, LocalDateTime paymentDeadline, LocalDateTime departedAt,
                         LocalDate expectedShippingDate, List<Country> countries, List<String> allowedActions,
                         Production production, String thumbnailUrl, String goodsType, Integer maxQuantityPerPerson,
                         long fundedAmount, LocalDateTime fundingEndAt, List<Project.PriceTier> priceTiers, long paidQuantity,
                         RecruitmentDecision recruitmentDecision, Artist artist,
                         @Schema(allowableValues={"SHIPPING_DELAY","GOAL_NOT_REACHED","PAYMENT_INCOMPLETE","PAYMENT_INCOMPLETE_RISK"}) List<String> attentionReasons,
                         PaymentSummary paymentSummary, PageResponse<Participant> pendingParticipants, List<History> history,
                         @Schema(example = "PRODUCTION_COMPLETE") String displayState, String failureReason,
                         @Schema(description = "결제 다시 알리기를 다시 보낼 수 있는 시각. 지금 보낼 수 있거나 결제 진행 중이 아니면 null",
                                 example = "2026-12-12T15:00:00", nullable = true)
                         LocalDateTime nextReminderAvailableAt,
                         @Schema(description="최근 작가 운영 알림의 재확인 상태 PENDING/DUE/RESOLVED", allowableValues={"PENDING","DUE","RESOLVED"}) String followUpStatus,
                         @Schema(description="현재 결제 다시 알리기 가능 여부. 미결제 대상·기한·12시간 간격을 모두 확인합니다") boolean canRemind) {}

    @Schema(name = "StudioProjectCountry")
    public record Country(@Schema(example = "JP") String countryCode, @Schema(example = "30") int quantity,
                          @Schema(example = "13") int participantCount, @Schema(example = "SHIPPED") String shipmentStatus,
                          @Schema(example = "EMS") String carrier, @Schema(example = "EG12345678JP") String trackingNumber,
                          @Schema(example = "https://example.com/tracking") String trackingUrl,
                          @Schema(example = "2027-01-12T14:20:00") LocalDateTime shippedAt,
                          @Schema(example = "2500") int feePerUnit, ProjectCountry.ShippingTier nextShippingTier,
                          @Schema(description = "결제 완료이며 유효한 제작·발송·수령 뱃표 인원") long shipmentParticipantCount,
                          @Schema(description = "결제 완료이며 유효한 제작·발송·수령 굿즈 수량") long shipmentQuantity,
                          @Schema(description = "이번에 발송 가능한 PRODUCTION 뱃표 인원. 발송 후 0") long pendingShipmentCount,
                          @Schema(description = "작가가 국제 발송할 그 나라 물류센터. 운영자가 등록하기 전이면 null", nullable = true)
                          Destination destination) {}
    @Schema(description = "국제 발송 받는 곳")
    public record Destination(@Schema(example = "일본 물류센터") String hubName,
                              @Schema(description = "물류센터 주소. 주소 등록 전이면 null", nullable = true,
                                      example = "운영자가 등록한 물류센터 주소") String address) {}
    public record Production(@Schema(example = "2027-01-04T10:00:00") LocalDateTime startedAt,
                             @Schema(example = "2027-01-08T12:30:00") LocalDateTime sampleCompletedAt,
                             @Schema(example = "2027-01-18T13:00:00") LocalDateTime completedAt,
                             @Schema(example = "true") boolean canShip) {}
    public record RecruitmentDecision(String status, LocalDateTime decideBy) {}
    public record Artist(@Schema(example = "3") Long artistId, @Schema(example = "하린") String name) {}
    public record PaymentSummary(long cardAmount, long usdcAmountKrw) {}
    public record History(String action, LocalDateTime occurredAt) {}
    public record Participant(@Schema(example = "1019") Long participationId, @Schema(example = "달빛여우") String nickname,
                              @Schema(example = "JP") String countryCode, @Schema(example = "2") int quantity,
                              @Schema(example = "2026-12-12T13:00:00") LocalDateTime boardedAt,
                              @Schema(example = "BOARDING") Participation.Type type,
                              @Schema(example = "DEPARTURE_PENDING") ParticipationStatus status,
                              @Schema(example = "PAID") ParticipationPayment.Status paymentStatus) {}
}
