package com.jogakbo.domain.common.dto.response;

import com.jogakbo.domain.project.entity.ProjectCountry.ShippingTier;
import com.jogakbo.global.common.ExchangeRates.RegistrationRate;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record RegistrationPolicyResponse(
        @Schema(description = "배송 설정 스냅샷 버전. 설정 전에는 0입니다.") long version,
        @Schema(description = "신규 공동제작에 선택 가능한 배송국과 저장된 원화 배송비 구간") List<ShippingCountry> shippingCountries,
        @Schema(description = "실제 설정에서 읽은 원화 대비 USD 표시 환율. 준비되지 않으면 null", nullable = true)
        RegistrationRate displayExchangeRate,
        @Schema(description = "원화 기준 표시 환율 목록(USD·JPY·PHP). 준비되지 않은 통화는 제외. 기존 단일 USD 필드는 유지합니다.")
        List<RegistrationRate> displayExchangeRates
) {
    @Schema(name = "RegistrationShippingCountry")
    public record ShippingCountry(
            @Schema(example = "JP") String countryCode,
            List<ShippingTier> shippingTiers,
            @Schema(description = "신규 등록 DDP 정책이 확정·저장되지 않아 현재 null. 면세나 0원을 뜻하지 않습니다.", nullable = true)
            Boolean dutiesIncluded
    ) {}
}
