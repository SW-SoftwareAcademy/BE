package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.global.common.PriceDisplay;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "사용자 설정 통화의 참고 금액입니다. 청구액은 결제 요청 또는 영수증에서 확인합니다.")
public record DisplayAmounts(PriceDisplay unitPrice, PriceDisplay itemAmount, PriceDisplay bundleShippingFee,
                             PriceDisplay domesticShippingFee, PriceDisplay dutiesAndTaxes,
                             PriceDisplay totalAmount, PriceDisplay quotedTotalAmount) {}
