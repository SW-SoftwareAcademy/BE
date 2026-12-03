package com.jogakbo.domain.project.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDate;

public record ProjectShippingDateUpdate(
        @NotNull @Schema(description = "새 예상 발송 시작일. 오늘과 전체 결제 마감 날짜보다 뒤여야 합니다.", example = "2027-02-15")
        LocalDate expectedShippingDate,
        @NotNull @PositiveOrZero @Schema(description = "공동제작 상세에서 조회한 version 값", example = "3") Long expectedVersion
) {}
