package com.jogakbo.domain.survey.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public final class SurveyResponses {
    private SurveyResponses() {}

    public record Request(@NotNull @Positive
                          @Schema(description = "희망 수량. 1인 최대 수량을 넘을 수 없습니다.", example = "2") Integer quantity) {}

    public record Saved(@Schema(example = "11") Long surveyId, @Schema(example = "2") int quantity,
                        @Schema(description = "응답 시 회원의 현재 위치", example = "JP") String countryCode,
                        @Schema(example = "43") long respondentCount, @Schema(example = "70") long requestedQuantity,
                        @Schema(description = "전체 희망 수량으로 계산한 예상 단가(원)", example = "10500") int estimatedUnitPrice) {}

    public record Removed(@Schema(example = "11") Long surveyId, @Schema(example = "42") long respondentCount,
                          @Schema(example = "68") long requestedQuantity,
                          @Schema(description = "취소 반영 후 예상 단가(원)", example = "10500") int estimatedUnitPrice) {}
}
