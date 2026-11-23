package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.dto.response.BoardingQuote;
import com.jogakbo.domain.participation.dto.response.DisplayAmounts;
import com.jogakbo.domain.participation.entity.Participation.Estimate;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.global.exception.InvalidInputException;
import com.jogakbo.global.common.ExchangeRates.DisplayQuote;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

record BoardingPricing(Estimate estimate, int feePerUnit, ProjectCountry.ShippingTier nextTier) {

    static BoardingPricing calculate(Project project, ProjectCountry country, int quantity) {
        return calculate(project, country, quantity, (long) country.getQuantity() + quantity);
    }

    static BoardingPricing calculate(Project project, ProjectCountry country, int quantity, long countryQuantity) {
        long itemAmount = (long) project.getUnitPrice() * quantity;
        List<ProjectCountry.ShippingTier> tiers = country.getSortedShippingTiers();
        ProjectCountry.ShippingTier tier = country.shippingTierAt(countryQuantity, tiers);
        ProjectCountry.ShippingTier nextTier = tiers.stream()
                .filter(next -> next.fromQuantity() > countryQuantity && next.feePerUnit() < tier.feePerUnit())
                .findFirst().orElse(null);
        long bundleFee = (long) tier.feePerUnit() * quantity;
        if (itemAmount > Integer.MAX_VALUE || bundleFee > Integer.MAX_VALUE) {
            throw new InvalidInputException("quantity: 계산 가능한 금액 범위를 벗어났습니다.");
        }
        int domesticFee = country.getDomesticShippingFee();
        Long taxes = estimateTaxes(project, country, itemAmount);
        long total = Math.addExact(Math.addExact(itemAmount, bundleFee), domesticFee);
        if (taxes != null) {
            total = Math.addExact(total, taxes);
        }
        if (total > Integer.MAX_VALUE) {
            throw new InvalidInputException("quantity: 계산 가능한 금액 범위를 벗어났습니다.");
        }
        return new BoardingPricing(new Estimate(itemAmount, bundleFee, tier.fromQuantity(), domesticFee, taxes, total),
                tier.feePerUnit(), nextTier);
    }

    private static Long estimateTaxes(Project project, ProjectCountry country, long itemAmount) {
        if (!project.isDutiesIncluded()) {
            return 0L;
        }
        BigDecimal rate = country.getDutiesTaxRate();
        return rate == null ? null : rate.multiply(BigDecimal.valueOf(itemAmount))
                .setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    BoardingQuote response(Project project, ProjectCountry country, int quantity,
                           boolean waiting, long waitingCount, Integer expectedWaitingNumber, DisplayQuote quote) {
        Integer nextFee = nextTier == null ? null : nextTier.feePerUnit();
        var shipping = new BoardingQuote.Shipping(country.getQuantity(), feePerUnit, estimate.bundleShippingFee(),
                nextTier == null ? null : nextTier.fromQuantity(), nextFee, quote.price(feePerUnit), quote.price(nextFee));
        var display = new DisplayAmounts(quote.price(project.getUnitPrice()), quote.price(estimate.itemAmount()),
                quote.price(estimate.bundleShippingFee()), quote.price(estimate.domesticShippingFee()),
                quote.price(estimate.dutiesAndTaxes()), quote.price(estimate.totalAmount()), null);
        return new BoardingQuote(project.getId(), country.getCountryCode(), quantity, project.getMaxQuantityPerPerson(),
                project.getUnitPrice(), estimate.itemAmount(), shipping, estimate.domesticShippingFee(),
                estimate.dutiesAndTaxes(), estimate.totalAmount(), null, waiting, waitingCount, expectedWaitingNumber, display);
    }

    Integer quantityToNextTier(ProjectCountry country, int quantity) {
        return nextTier == null ? null : nextTier.fromQuantity() - country.getQuantity() - quantity;
    }
}
