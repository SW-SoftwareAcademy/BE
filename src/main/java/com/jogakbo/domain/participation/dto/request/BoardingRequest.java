package com.jogakbo.domain.participation.dto.request;

import com.jogakbo.domain.participation.entity.PaymentMethodType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record BoardingRequest(
        @NotNull @Positive Integer quantity,
        @NotNull PaymentMethodType paymentMethodType,
        @Positive Long cardId
) {}
