package com.jogakbo.domain.goodsanalysis.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record GoodsAnalysisRunRequest(
        @NotNull @PositiveOrZero @Schema(description = "직전 조회한 version", example = "3") Long expectedVersion
) {}
