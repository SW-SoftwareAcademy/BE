package com.jogakbo.domain.project.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDateTime;

public record ProjectStatusUpdate(
        @NotNull @Schema(description = "실행할 공동제작 상태 변경 동작", example = "START_PRODUCTION") Action action,
        @NotNull @PositiveOrZero @Schema(description = "공동제작 상세에서 조회한 version 값", example = "3") Long expectedVersion,
        @Schema(description = "연장 동작에 필요한 새 마감 시각입니다. 기존 마감과 현재 시각보다 뒤여야 합니다.",
                example = "2027-01-03T23:59:59") LocalDateTime deadline
) {
    public enum Action { EXTEND_RECRUITMENT, EXTEND_PAYMENT, CONFIRM_FAILURE, COMPLETE_PAYMENT, START_PRODUCTION, COMPLETE_PRODUCTION }
}
