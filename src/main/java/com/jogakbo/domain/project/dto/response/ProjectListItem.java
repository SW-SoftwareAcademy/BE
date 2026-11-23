package com.jogakbo.domain.project.dto.response;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectDisplayState;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.global.common.PriceDisplay;
import com.jogakbo.global.common.ExchangeRates.DisplayQuote;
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
        PriceDisplay displayPrice,
        PriceDisplay displayFundedAmount,
        PriceDisplay displayGoalAmount
) {
    public static ProjectListItem from(Project project, long participants, long paidCount, boolean viewerPaid, DisplayQuote quote) {
        var stage = ProjectDisplayState.forViewer(project, viewerPaid);
        boolean payment = stage == ProjectDisplayState.PAYMENT || stage == ProjectDisplayState.PAYMENT_COMPLETE;
        boolean showShipping = project.getStatus() == ProjectStatus.PRODUCTION && project.getExpectedShippingDate() != null;
        String thumbnail = project.getImageUrls().isEmpty() ? null : project.getImageUrls().getFirst();
        return new ProjectListItem(project.getId(), project.getTitle(), project.getArtist().getArtistName(),
                thumbnail, stage, project.getUnitPrice(), project.getAchievementRate(),
                project.getFundedAmount(), project.getGoalAmount(), project.getCurrentQuantity(),
                project.getFundingEndAt(), participants, payment ? paidCount : null, payment ? project.getPaymentDeadline() : null,
                showShipping ? project.getExpectedShippingDate().getMonthValue() + "월 발송 예정" : null, "PROJECT", null,
                quote.price(project.getUnitPrice()), quote.price(project.getFundedAmount()), quote.price(project.getGoalAmount()));
    }

    public static ProjectListItem from(Survey survey, DisplayQuote quote) {
        String thumbnail = survey.getImageUrls().isEmpty() ? null : survey.getImageUrls().getFirst();
        int unitPrice = survey.getPriceTiers().getFirst().unitPrice();
        return new ProjectListItem(null, survey.getTitle(), survey.getArtist().getArtistName(),
                thumbnail, ProjectDisplayState.SURVEY, unitPrice, 0, 0,
                survey.getGoalAmount(), 0, survey.getDeadline(), 0L, null, null, null, "SURVEY", survey.getId(),
                quote.price(unitPrice), quote.price(0), quote.price(survey.getGoalAmount()));
    }
}
