package com.jogakbo.domain.project.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

public record ProjectShipmentRequest(
        @Schema(description = "배송 업체명", example = "EMS") @NotBlank @Size(max = 50) String carrier,
        @Schema(description = "국가별 묶음 운송장 번호", example = "EG12345678JP")
        @NotBlank @Size(max = 50) String trackingNumber,
        @Schema(description = "선택 입력인 HTTP 또는 HTTPS 배송 조회 링크", example = "https://example.com/tracking")
        @Size(max = 500) String trackingUrl,
        @Schema(description = "내 공동제작 관리 상세에서 조회한 버전", example = "3")
        @NotNull @PositiveOrZero Long expectedVersion
) {}
