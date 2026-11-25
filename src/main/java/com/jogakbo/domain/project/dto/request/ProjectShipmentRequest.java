package com.jogakbo.domain.project.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

public record ProjectShipmentRequest(
        @Schema(description = "배송 업체명", example = "EMS") @NotBlank @Size(max = 50) String carrier,
        @Schema(description = "국가별 묶음 운송장 번호", example = "EG12345678JP")
        @NotBlank @Size(max = 50) String trackingNumber,
        @Schema(description = "선택 국제 배송 조회 HTTP(S) 링크. 저장값 우선, 생략한 EMS 13자리 번호는 조회 시 공식 링크 자동 생성. 그 외 업체는 링크 없으면 null", example = "https://example.com/tracking")
        @Size(max = 500) String trackingUrl,
        @Schema(description = "내 공동제작 관리 상세에서 조회한 버전", example = "3")
        @NotNull @PositiveOrZero Long expectedVersion
) {}
