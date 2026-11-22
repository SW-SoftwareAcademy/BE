package com.jogakbo.domain.terms.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AgreementRequest(
        @Schema(description = "약관 조회 응답의 약관 ID") @NotBlank String termsId,
        @Schema(description = "이 약관에 동의하면 true") @NotNull Boolean agreed
) {}
