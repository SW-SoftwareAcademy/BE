package com.jogakbo.global.common;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "회원의 표시 통화를 적용한 참고 금액. 카드 청구액은 결제 요청에서 확인합니다.")
public record PriceDisplay(
        @Schema(example = "KRW", allowableValues = {"KRW", "USD", "JPY", "PHP"}) String currency,
        @Schema(example = "10500") BigDecimal amount
) {}
