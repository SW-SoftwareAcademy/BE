package com.jogakbo.domain.project.dto.response;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Month;
import java.time.format.TextStyle;
import java.util.Locale;
import com.jogakbo.domain.translation.dto.LocalizedView;
import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectDisplayState;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.global.common.PriceDisplay;
import com.jogakbo.global.common.ExchangeRates.DisplayQuote;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@TranslationView(type="PROJECT_SURVEY",id="projectId",fields={"title"})
public record ProjectListItem(
        Long projectId,
        String title,
        String artistName,
        @Schema(description = "작가 ID. 같은 이름의 작가를 구분할 때 사용합니다", example = "3") Long artistId,
        String thumbnailUrl,
        ProjectDisplayState status,
        int unitPrice,
        long achievementRate,
        long fundedAmount,
        long goalAmount,
        @Schema(description = "공동제작은 현재 모인 수량, 수요조사는 희망 수량 합계") int currentQuantity,
        LocalDateTime deadline,
        @Schema(description = "공동제작은 탑승 인원, 수요조사는 응답 인원") Long participantCount,
        Long paidCount,
        LocalDateTime paymentDeadline,
        String expectedShippingText,
        @Schema(allowableValues = {"PROJECT", "SURVEY"}, example = "PROJECT") String type,
        @Schema(example = "11") Long surveyId,
        PriceDisplay displayPrice,
        PriceDisplay displayFundedAmount,
        PriceDisplay displayGoalAmount,
        @Schema(description = "공동제작·수요조사의 실제 등록 시각. LATEST 정렬 기준") LocalDateTime createdAt
) implements LocalizedView {
    private static final String SHIPPING_SUFFIX = "월 발송 예정";

    @Override
    public void localize(ObjectNode node, String language) {
        if (expectedShippingText == null || "ko".equals(language)) return;
        int month = Integer.parseInt(expectedShippingText.substring(0, expectedShippingText.length() - SHIPPING_SUFFIX.length()));
        node.put("expectedShippingText", "ja".equals(language) ? month + "月発送予定"
                : "Ships in " + Month.of(month).getDisplayName(TextStyle.FULL, Locale.ENGLISH));
    }

    public static ProjectListItem from(Project project, long participants, long paidCount, boolean viewerPaid, DisplayQuote quote) {
        var stage = ProjectDisplayState.forViewer(project, viewerPaid);
        boolean payment = stage == ProjectDisplayState.PAYMENT || stage == ProjectDisplayState.PAYMENT_COMPLETE;
        boolean showShipping = project.getStatus() == ProjectStatus.PRODUCTION && project.getExpectedShippingDate() != null;
        String thumbnail = project.getImageUrls().isEmpty() ? null : project.getImageUrls().getFirst();
        return new ProjectListItem(project.getId(), project.getTitle(), project.getArtist().getArtistName(),
                project.getArtist().getId(), thumbnail, stage, project.getUnitPrice(), project.getAchievementRate(),
                project.getFundedAmount(), project.getGoalAmount(), project.getCurrentQuantity(),
                project.getFundingEndAt(), participants, payment ? paidCount : null, payment ? project.getPaymentDeadline() : null,
                showShipping ? project.getExpectedShippingDate().getMonthValue() + SHIPPING_SUFFIX : null, "PROJECT", null,
                quote.price(project.getUnitPrice()), quote.price(project.getFundedAmount()), quote.price(project.getGoalAmount()), project.getCreatedAt());
    }

    public static ProjectListItem from(Survey survey, long respondentCount, long requestedQuantity, DisplayQuote quote) {
        String thumbnail = survey.getImageUrls().isEmpty() ? null : survey.getImageUrls().getFirst();
        int unitPrice = survey.getPriceTiers().getFirst().unitPrice();
        return new ProjectListItem(null, survey.getTitle(), survey.getArtist().getArtistName(), survey.getArtist().getId(),
                thumbnail, ProjectDisplayState.SURVEY, unitPrice, 0, 0,
                survey.getGoalAmount(), Math.toIntExact(requestedQuantity), survey.getDeadline(), respondentCount, null, null, null,
                "SURVEY", survey.getId(),
                quote.price(unitPrice), quote.price(0), quote.price(survey.getGoalAmount()), survey.getCreatedAt());
    }
}
