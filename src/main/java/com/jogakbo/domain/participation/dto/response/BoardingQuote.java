package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.global.common.PriceDisplay;

public record BoardingQuote(
        Long projectId, String countryCode, int quantity, Integer maxQuantityPerPerson, int unitPrice,
        long itemAmount, Shipping shipping, int domesticShippingFee, Long dutiesAndTaxes,
        long totalAmount, Integer totalAmountUsd, boolean waiting, long waitingCount, Integer expectedWaitingNumber,
        DisplayAmounts displayAmounts
) {
    public record Shipping(int countryQuantity, int feePerUnit, long bundleShippingFee,
                           Integer nextTierQuantity, Integer nextTierFeePerUnit,
                           PriceDisplay displayFeePerUnit, PriceDisplay displayNextTierFeePerUnit) {}
}
