package com.jogakbo.domain.participation.dto.request;

import com.jogakbo.domain.participation.entity.PaymentMethodType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record BoardingRequest(
        @Schema(description = "신청할 굿즈 수량. 공동제작의 1인 구매 한도를 적용합니다.", example = "2") @NotNull @Positive Integer quantity,
        @Schema(description = "결제 예정 수단. CARD는 결제 기간에 카드 결제창을 이용하고, USDC는 등록 지갑을 사용합니다.", example = "CARD")
        @NotNull PaymentMethodType paymentMethodType,
        @Schema(description = "이전 앱에서 CARD 탑승에 보내는 본인의 등록 카드 ID. 카드 단건 결제와 USDC 탑승은 생략합니다.")
        @Positive Long cardId
) {}
