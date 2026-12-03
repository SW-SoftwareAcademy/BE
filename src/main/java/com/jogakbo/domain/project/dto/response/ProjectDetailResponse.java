package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectDisplayState;
import com.jogakbo.global.common.PriceDisplay;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@TranslationView(type="PROJECT",id="projectId",fields={"title","goodsSummary=goodsInfo.summary","goodsSize=goodsInfo.size","goodsMaterial=goodsInfo.material","goodsComposition=goodsInfo.composition","kStory"})
public record ProjectDetailResponse(
        Long projectId,
        String title,
        ProjectDisplayState status,
        ArtistSummary artist,
        List<String> imageUrls,
        Integer unitPrice,
        List<Project.PriceTier> priceTiers,
        Recruitment recruitment,
        Schedule schedule,
        Shipping shipping,
        GoodsInfo goodsInfo,
        Integer maxQuantityPerPerson,
        String kStory,
        Integer likeCount,
        Boolean liked,
        Long inquiryCount,
        PaymentProgress paymentProgress,
        @Schema(description = "결제 진행 중 대기 인원입니다.")
        Long waitingCount,
        Participation myParticipation,
        @Schema(description = "모집 실패 확정이면 status=CLOSED와 함께 제공됩니다. 일반 CLOSED에서는 null이며 CLOSED만으로 실패를 판단하지 않습니다.", nullable = true)
        Failure failure,
        PriceDisplay displayPrice,
        List<DisplayPriceTier> displayPriceTiers,
        @Schema(description = "내려간 배의 실제 환불 작업 상태. NO_REFUND=환불 대상 없음, IN_PROGRESS=진행 중, "
                + "ACTION_REQUIRED=추가 조치 필요, INTEGRATION_PENDING=연동 대기, COMPLETED=실제 환불 완료. "
                + "POLICY_PENDING은 정책 확정 전의 기존 작업이며 완료가 아닙니다. 일반 공동제작 또는 작업이 없으면 null. 본인의 결제 건이 발송된 국가에만 있으면 NO_REFUND. "
                + "COMPLETED일 때만 환불 완료 문구를 표시합니다.",
                allowableValues = {"NO_REFUND", "IN_PROGRESS", "ACTION_REQUIRED", "INTEGRATION_PENDING", "COMPLETED", "POLICY_PENDING"},
                nullable = true)
        String refundStatus,
        @Schema(description = "공유 완료 후 공유 기록 API에 접수된 횟수. 과거 미수집 공유는 포함하지 않습니다.") Long shareCount
) {
    public static ProjectDetailResponse takenDown(Project project, String refundStatus) {
        return new ProjectDetailResponse(project.getId(), project.getTitle(), ProjectDisplayState.TAKEN_DOWN, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, refundStatus, null);
    }

    public record ArtistSummary(Long artistId, String name, boolean verified, String profileImageUrl, boolean following) {}
    public record Recruitment(int goalQuantity, int currentQuantity, long participantCount, LocalDateTime deadline,
                              long fundedAmount, long goalAmount, long achievementRate,
                              PriceDisplay displayFundedAmount, PriceDisplay displayGoalAmount) {}
    public record Schedule(LocalDate fundingStartDate, LocalDate fundingEndDate, LocalDate paymentDate,
                           LocalDate expectedShippingDate) {}
    public record Shipping(boolean shippableToMyCountry, boolean dutiesIncluded, List<ShippingCountry> countries) {}
    public record ShippingCountry(String countryCode, int participantCount, int quantity, int feePerUnit,
                                  boolean isMyCountry, PriceDisplay displayFeePerUnit) {}
    public record DisplayPriceTier(int fromQuantity, PriceDisplay unitPrice) {}
    public record GoodsInfo(String summary, String size, String material, String composition) {}
    public record PaymentProgress(long participantCount, Long paidCount, LocalDateTime paymentDeadline,
                                  long paidAmount, LocalDateTime paymentCompletedAt, PriceDisplay displayPaidAmount) {}
    public record Participation(Long participationId,
                                @Schema(allowableValues = {"BOARDING", "WAITING"}) String type,
                                Integer boardingNumber, Integer waitingNumber, Integer quantity,
                                @Schema(allowableValues = {"BOARDING", "WAITING", "PAYMENT_PENDING",
                                        "DEPARTURE_PENDING", "PRODUCTION", "SHIPPED"}) String status) {}
    public record Failure(String reason, int currentQuantity, int goalQuantity, Long paidCount,
                          long participantCount, Long myRefundAmount) {}
}
