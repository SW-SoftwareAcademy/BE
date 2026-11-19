package com.jogakbo.domain.project.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record ShippingPolicyUpdate(
        @Schema(description = "운영 배송비 설정에서 조회한 버전", example = "0")
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotEmpty List<@NotNull @Valid Country> countries
) {
    @Schema(name = "ShippingPolicyCountryUpdate")
    public record Country(
            @Schema(allowableValues = {"JP", "US", "PH"}, example = "JP") @NotBlank String countryCode,
            @NotEmpty List<@NotNull @Valid Tier> tiers
    ) {}

    public record Tier(
            @Schema(description = "이 구간을 적용할 최소 수량", example = "1") @NotNull @Positive Integer fromQuantity,
            @Schema(description = "개당 묶음 배송비. 단위는 원입니다.", example = "3000")
            @NotNull @PositiveOrZero Integer feePerUnit
    ) {}
}
