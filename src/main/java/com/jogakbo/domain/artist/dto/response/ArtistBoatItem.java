package com.jogakbo.domain.artist.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.global.common.PriceDisplay;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Schema(oneOf = {ArtistBoatItem.SurveyBoat.class, ArtistBoatItem.ProjectBoat.class}, discriminatorProperty = "type")
public sealed interface ArtistBoatItem {
    record MyParticipation(Long participationId, Integer boardingNumber, Integer waitingNumber, ParticipationStatus status) {}
    record DisplayPriceTier(int minQuantity, PriceDisplay unitPrice) {}

    @Schema(name = "ArtistSurveyBoat")
    @TranslationView(type="SURVEY",id="surveyId",fields={"title","description"})
    record SurveyBoat(@Schema(allowableValues = "SURVEY") String type, Long surveyId, String title,
                      String description, String thumbnailUrl, LocalDate deadline, long respondentCount,
                      long requestedQuantity, int estimatedUnitPrice, List<Survey.PriceTier> priceTiers,
                      Integer myResponseQuantity, PriceDisplay displayEstimatedUnitPrice,
                      List<DisplayPriceTier> displayPriceTiers) implements ArtistBoatItem {}

    @Schema(name = "ArtistProjectBoat")
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
    record ProjectBoat(@Schema(allowableValues = "PROJECT") String type, Long projectId, String title,
                       String thumbnailUrl, ProjectStatus status, LocalDate deadline, int unitPrice,
                       int goalQuantity, int currentQuantity, List<String> shipCountryCodes,
                       MyParticipation myParticipation, PriceDisplay displayUnitPrice,
                       @Schema(description = "공동제작 목표 금액(KRW)", example = "300000") long goalAmount,
                       @Schema(description = "현재 모집 금액(KRW)", example = "360000") long fundedAmount,
                       @Schema(description = "목표 금액 대비 모집 금액 비율(%). 정수 반올림하며 100을 초과할 수 있습니다.", example = "120")
                       long achievementRate, PriceDisplay displayGoalAmount,
                       PriceDisplay displayFundedAmount,
                       @Schema(description = "출항(제작 완료) 시각. 제작 완료 전이면 null", example = "2026-11-10T15:00:00", nullable = true)
                       LocalDateTime departedAt,
                       @Schema(description = "나라별 국제 발송 중 가장 최근 발송 시각. 발송 전이면 null", example = "2026-12-02T11:00:00", nullable = true)
                       LocalDateTime lastShippedAt) implements ArtistBoatItem {}
}
