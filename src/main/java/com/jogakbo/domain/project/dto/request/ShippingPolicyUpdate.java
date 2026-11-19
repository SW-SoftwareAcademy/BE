package com.jogakbo.domain.project.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record ShippingPolicyUpdate(@NotNull @PositiveOrZero Long expectedVersion,
                                   @NotEmpty List<@NotNull @Valid Country> countries) {
    public record Country(@NotBlank String countryCode, @NotEmpty List<@NotNull @Valid Tier> tiers) {}
    public record Tier(@NotNull @Positive Integer fromQuantity, @NotNull @PositiveOrZero Integer feePerUnit) {}
}
