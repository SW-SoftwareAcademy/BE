package com.jogakbo.domain.common.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record CountriesResponse(
        @Schema(description = "표시 순서의 공용 국가 목록. 화면별 허용 범위는 해당 API를 따릅니다.")
        List<Country> countries,
        RegistrationPolicyResponse registrationPolicy
) {
    @Schema(name = "CommonCountry")
    public record Country(
            @Schema(description = "가입·국가 설정·배송지에 전달할 국가 코드", example = "JP") String countryCode,
            @Schema(description = "선택한 언어의 국가 이름", example = "일본") String name,
            @Schema(description = "나라별 USDC 지원 정보. 실제 결제 가능 상태나 배송 가능 여부를 뜻하지 않습니다.", example = "true")
            boolean usdcAvailable,
            @Schema(description = "같은 registrationPolicy 버전에서 신규 공동제작에 선택 가능한 배송국 여부") boolean shippingSupported
    ) {}
}
