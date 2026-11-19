package com.jogakbo.domain.participation.dto.response;

public record BoardingQuote(
        Long projectId, String countryCode, int quantity, Integer maxQuantityPerPerson, int unitPrice,
        long itemAmount, Shipping shipping, int domesticShippingFee, Long dutiesAndTaxes,
        long totalAmount, Integer totalAmountUsd, boolean waiting, long waitingCount, Integer expectedWaitingNumber
) {
    public record Shipping(int countryQuantity, int feePerUnit, long bundleShippingFee,
                           Integer nextTierQuantity, Integer nextTierFeePerUnit) {}
}
