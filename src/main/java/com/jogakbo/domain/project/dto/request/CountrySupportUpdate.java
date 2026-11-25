package com.jogakbo.domain.project.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record CountrySupportUpdate(
        @NotNull @Schema(description = "신규 공동제작 배송 지원 여부", example = "false") Boolean enabled,
        @NotNull @PositiveOrZero @Schema(description = "운영 설정에서 조회한 현재 버전", example = "4") Long expectedVersion
) {}
