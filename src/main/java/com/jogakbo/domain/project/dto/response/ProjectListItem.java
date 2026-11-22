package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectDisplayState;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.global.common.PriceDisplay;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record ProjectListItem(
        Long projectId,
        String title,
        String artistName,
        String thumbnailUrl,
        ProjectDisplayState status,
        int unitPrice,
        long achievementRate,
        long fundedAmount,
        long goalAmount,
        int currentQuantity,
        LocalDateTime deadline,
        Long participantCount,
        Long paidCount,
        LocalDateTime paymentDeadline,
        String expectedShippingText,
        @Schema(allowableValues = {"PROJECT", "SURVEY"}, example = "PROJECT") String type,
        @Schema(example = "11") Long surveyId,
        PriceDisplay displayPrice
) {
    public static ProjectListItem from(Project project, long participants, long paidCount, boolean viewerPaid, PriceDisplay displayPrice) {
        var stage = ProjectDisplayState.forViewer(project, viewerPaid);
        boolean payment = stage == ProjectDisplayState.PAYMENT || stage == ProjectDisplayState.PAYMENT_COMPLETE;
        boolean showShipping = project.getStatus() == ProjectStatus.PRODUCTION && project.getExpectedShippingDate() != null;
        String thumbnail = project.getImageUrls().isEmpty() ? null : project.getImageUrls().getFirst();
        return new ProjectListItem(project.getId(), project.getTitle(), project.getArtist().getArtistName(),
                thumbnail, stage, project.getUnitPrice(), project.getAchievementRate(),
                project.getFundedAmount(), project.getGoalAmount(), project.getCurrentQuantity(),
                project.getFundingEndAt(), participants, payment ? paidCount : null, payment ? project.getPaymentDeadline() : null,
                showShipping ? project.getExpectedShippingDate().getMonthValue() + "월 발송 예정" : null, "PROJECT", null, displayPrice);
    }

    public static ProjectListItem from(Survey survey, PriceDisplay displayPrice) {
        String thumbnail = survey.getImageUrls().isEmpty() ? null : survey.getImageUrls().getFirst();
        return new ProjectListItem(null, survey.getTitle(), survey.getArtist().getArtistName(),
                thumbnail, ProjectDisplayState.SURVEY, survey.getPriceTiers().getFirst().unitPrice(), 0, 0,
                survey.getGoalAmount(), 0, survey.getDeadline(), 0L, null, null, null, "SURVEY", survey.getId(), displayPrice);
    }
}
