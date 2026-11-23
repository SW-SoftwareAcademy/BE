package com.jogakbo.domain.participation.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "결제 요청에서 고정한 실제 카드 청구액과 확인된 전액 환불액")
public record CardCharge(
        @Schema(example = "USD", allowableValues = {"USD", "KRW"}) String currency,
        @Schema(description = "통화 최소 단위. USD는 센트, KRW는 원입니다.", example = "2428") int amountMinor,
        @Schema(description = "같은 통화와 단위의 환불액. 환불 전에는 null", nullable = true) Integer refundedAmountMinor
) {
    public static CardCharge from(ParticipationPayment payment) {
        return new CardCharge(payment.checkoutCurrency(), payment.checkoutAmountMinor(), payment.getRefundedAmount());
    }

    @JsonProperty
    @Schema(description = "실제 청구액을 통화의 기본 단위로 표현한 값", example = "24.28")
    public BigDecimal amount() {
        return BigDecimal.valueOf(amountMinor, "USD".equals(currency) ? 2 : 0);
    }
}
