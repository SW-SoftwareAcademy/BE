package com.jogakbo.domain.terms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AgreementRequest(@NotBlank String termsId, @NotNull Boolean agreed) {}
