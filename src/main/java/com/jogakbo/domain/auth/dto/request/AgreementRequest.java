package com.jogakbo.domain.auth.dto.request;

import jakarta.validation.constraints.*;

public record AgreementRequest(@NotBlank String termsId, @NotBlank String version, @NotNull Boolean agreed) {}

