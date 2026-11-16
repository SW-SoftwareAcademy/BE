package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record ProjectDetailResponse(
        Long projectId,
        String title,
        ProjectStatus status,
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
        @Schema(description = "좋아요 연동 전에는 false를 반환합니다.")
        Boolean liked,
        @Schema(description = "공동제작 문의 연동 전에는 null을 반환합니다.")
        Integer inquiryCount,
        PaymentProgress paymentProgress,
        @Schema(description = "대기 탑승 연동 전에는 null을 반환합니다.")
        Integer waitingCount,
        Participation myParticipation,
        Failure failure
) {
    public static ProjectDetailResponse takenDown(Project project) {
        return new ProjectDetailResponse(project.getId(), project.getTitle(), project.getStatus(), null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    public record ArtistSummary(Long artistId, String name, boolean verified, String profileImageUrl, boolean following) {}
    public record Recruitment(int goalQuantity, int currentQuantity, long participantCount, LocalDateTime deadline,
                              long fundedAmount, long goalAmount, long achievementRate) {}
    public record Schedule(LocalDate fundingStartDate, LocalDate fundingEndDate, LocalDate paymentDate,
                           LocalDate expectedShippingDate) {}
    public record Shipping(boolean shippableToMyCountry, boolean dutiesIncluded, List<ShippingCountry> countries) {}
    public record ShippingCountry(String countryCode, int participantCount, int quantity, int feePerUnit,
                                  boolean isMyCountry) {}
    public record GoodsInfo(String summary, String size, String material, String composition) {}
    public record PaymentProgress(long participantCount, Long paidCount, LocalDateTime paymentDeadline) {}
    public record Participation(Long participationId, String type, Integer boardingNumber, Integer waitingNumber,
                                Integer quantity, String status) {}
    public record Failure(String reason, int currentQuantity, int goalQuantity, Long paidCount,
                          long participantCount, Long myRefundAmount) {}
}
