package com.jogakbo.domain.member.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;

public record MemberLocaleUpdateRequest(
        @Pattern(regexp = "[A-Za-z]{2}")
        @Schema(description = "현재 국가 코드. 국가 변경은 탑승 상태 검증 연동 후 지원합니다.", example = "KR")
        String countryCode,
        @Pattern(regexp = "ko|en|ja|fil")
        @Schema(allowableValues = {"ko", "en", "ja", "fil"}, example = "ko")
        String preferredLanguage,
        @Schema(example = "KRW") DisplayCurrency displayCurrency
) {
    public enum DisplayCurrency { KRW, USD, JPY }
}
