package com.jogakbo.domain.report.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record ProjectTakedownRequest(
        @Schema(description = "내림 사유 1~500자. 작가 알림과 처리 기록에 남습니다.", example = "발송 지연 후 연락이 닿지 않아요.")
        @NotBlank @Size(max = 500) String reason,
        @Schema(description = "관리자 공동제작 상세(B12)의 version", example = "3")
        @NotNull @PositiveOrZero Long expectedVersion
) {}
