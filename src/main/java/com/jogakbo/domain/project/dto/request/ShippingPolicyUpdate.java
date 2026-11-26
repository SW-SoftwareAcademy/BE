package com.jogakbo.domain.project.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record ShippingPolicyUpdate(
        @Schema(description = "운영 배송비 설정에서 조회한 버전", example = "0")
        @NotNull @PositiveOrZero Long expectedVersion,
        @Schema(description = "설정할 국가별 배송비 정책 목록") @NotEmpty List<@NotNull @Valid Country> countries
) {
    @Schema(name = "ShippingPolicyCountryUpdate")
    public record Country(
            @Schema(description = "배송비를 설정할 발송 대상 국가 코드", allowableValues = {"JP", "US", "PH"}, example = "JP") @NotBlank String countryCode,
            @Schema(description = "주문 수량 구간별 배송비 목록") @NotEmpty List<@NotNull @Valid Tier> tiers,
            @Schema(description="나라별 관세·세금 비율(0~1). 생략·null은 기존 값을 유지, 신규 공동제작부터 적용")
            @DecimalMin("0") @DecimalMax("1") @Digits(integer=1, fraction=4) java.math.BigDecimal dutiesTaxRate
    ) { public Country(String code,List<Tier> tiers) { this(code,tiers,null); } }

    public record Tier(
            @Schema(description = "이 구간을 적용할 최소 수량", example = "1") @NotNull @Positive Integer fromQuantity,
            @Schema(description = "개당 묶음 배송비. 단위는 원입니다.", example = "3000")
            @NotNull @PositiveOrZero Integer feePerUnit
    ) {}
}
