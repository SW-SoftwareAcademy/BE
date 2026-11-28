package com.jogakbo.domain.member.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;

public record MemberLocaleUpdateRequest(
        @Pattern(regexp = "[A-Za-z]{2}")
        @Schema(description = "현재 국가 코드. 대기를 포함한 진행 중 뱃표가 있으면 국가 변경이 제한됩니다.", example = "KR")
        String countryCode,
        @Pattern(regexp = "ko|en|ja|fil")
        @Schema(description = "앱에서 사용할 표시 언어", allowableValues = {"ko", "en", "ja", "fil"}, example = "ko")
        String preferredLanguage,
        @Schema(description = "가격을 표시할 통화. KRW(원화), USD(달러), JPY(엔화), PHP(필리핀 페소)를 지원하며 결제 청구 통화와는 별개입니다.", example = "KRW") DisplayCurrency displayCurrency
) {
    public enum DisplayCurrency { KRW, USD, JPY, PHP }
}
