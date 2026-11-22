package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.participation.entity.ParticipationPayment;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "결제 요청에서 고정한 실제 카드 청구액과 확인된 전액 환불액")
public record CardCharge(
        @Schema(example = "USD", allowableValues = {"USD", "KRW"}) String currency,
        @Schema(description = "통화 최소 단위. USD는 센트, KRW는 원입니다.", example = "2428") int amountMinor,
        @Schema(description = "같은 통화와 단위의 환불액. 환불 전에는 null", nullable = true) Integer refundedAmountMinor
) {
    public static CardCharge from(ParticipationPayment payment) {
        return new CardCharge(payment.checkoutCurrency(), payment.checkoutAmountMinor(), payment.getRefundedAmount());
    }
}
