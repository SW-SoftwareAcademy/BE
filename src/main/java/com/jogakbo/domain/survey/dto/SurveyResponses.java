package com.jogakbo.domain.survey.dto;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.global.common.PriceDisplay;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDateTime;

public final class SurveyResponses {
    private SurveyResponses() {}

    @Schema(name = "SurveyResponseRequest")
    public record Request(@NotNull @Positive
                          @Schema(description = "희망 수량. 1인 최대 수량을 넘을 수 없습니다.", example = "2") Integer quantity) {}

    @Schema(name = "SurveyResponseSaved")
    public record Saved(@Schema(example = "11") Long surveyId, @Schema(example = "2") int quantity,
                        @Schema(description = "응답 시 회원의 현재 위치", example = "JP") String countryCode,
                        @Schema(example = "43") long respondentCount, @Schema(example = "70") long requestedQuantity,
                        @Schema(description = "전체 희망 수량으로 계산한 예상 단가(원)", example = "10500") int estimatedUnitPrice,
                        PriceDisplay displayEstimatedUnitPrice) {}

    @Schema(name = "SurveyResponseRemoved")
    public record Removed(@Schema(example = "11") Long surveyId, @Schema(example = "42") long respondentCount,
                          @Schema(example = "68") long requestedQuantity,
                          @Schema(description = "취소 반영 후 예상 단가(원)", example = "10500") int estimatedUnitPrice,
                          PriceDisplay displayEstimatedUnitPrice) {}

    @Schema(name = "SurveyResponseHistory")
    @TranslationView(type="SURVEY",id="surveyId",fields={"title"})
    public record History(@Schema(example = "11") Long surveyId,
                          @Schema(allowableValues = {"NORMAL", "ENCORE"}, example = "NORMAL") String surveyType,
                          @Schema(example = "단청 호랑이 키링") String title, @Schema(example = "하린") String artistName,
                          @Schema(example = "2026-11-20T14:00:00") LocalDateTime respondedAt,
                          @Schema(example = "2") int quantity, @Schema(example = "OPEN") Survey.Status status,
                          @Schema(description = "기한이 지났거나 결과가 확정됐는지 여부", example = "false") boolean closed,
                          @Schema(description = "공동제작으로 전환된 경우의 ID", example = "27") Long projectId) {}
}
