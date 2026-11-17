package com.jogakbo.domain.participation.dto.request;

import com.jogakbo.domain.participation.entity.PaymentMethodType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record BoardingRequest(
        @NotNull @Positive Integer quantity,
        @Schema(description = "결제 예정 수단. CARD는 등록 카드, USDC는 등록 지갑을 사용합니다.")
        @NotNull PaymentMethodType paymentMethodType,
        @Schema(description = "CARD일 때 필수인 본인의 등록 카드 ID. USDC일 때는 생략합니다.")
        @Positive Long cardId
) {}
