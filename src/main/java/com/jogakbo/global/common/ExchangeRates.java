package com.jogakbo.global.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

@Component
public class ExchangeRates {
    private final Optional<BigDecimal> krwPerUsd;
    private final Optional<BigDecimal> jpyPerUsd;

    public ExchangeRates(@Value("${app.exchange.krw-per-usd}") String krwRate,
                         @Value("${app.exchange.jpy-per-usd}") String jpyRate) {
        krwPerUsd = rate(krwRate, "FX_KRW_PER_USD");
        jpyPerUsd = rate(jpyRate, "FX_JPY_PER_USD");
    }

    public Optional<BigDecimal> usd(long krw) {
        return krwPerUsd.map(rate -> BigDecimal.valueOf(krw).divide(rate, 2, RoundingMode.HALF_UP));
    }

    public PriceDisplay display(long krw, String currency) {
        BigDecimal won = BigDecimal.valueOf(krw);
        if ("USD".equals(currency)) {
            return usd(krw).map(amount -> new PriceDisplay("USD", amount)).orElse(new PriceDisplay("KRW", won));
        }
        if ("JPY".equals(currency) && krwPerUsd.isPresent() && jpyPerUsd.isPresent()) {
            return new PriceDisplay("JPY", won.multiply(jpyPerUsd.get()).divide(krwPerUsd.get(), 0, RoundingMode.HALF_UP));
        }
        return new PriceDisplay("KRW", won);
    }

    private static Optional<BigDecimal> rate(String value, String name) {
        if (value.isBlank()) {
            return Optional.empty();
        }
        BigDecimal parsed = new BigDecimal(value.strip());
        if (parsed.signum() <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        return Optional.of(parsed);
    }
}
