package com.jogakbo.global.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

@Component
public class ExchangeRates {
    private final Snapshot configured;
    private final boolean live;
    private final Duration maxAge;
    private volatile Snapshot latest;

    public ExchangeRates(@Value("${app.exchange.krw-per-usd}") String krwRate,
                         @Value("${app.exchange.jpy-per-usd}") String jpyRate,
                         @Value("${app.exchange.php-per-usd}") String phpRate,
                         @Value("${app.exchange.open-exchange-rates-app-id}") String appId,
                         @Value("${app.exchange.max-age}") Duration maxAge) {
        configured = new Snapshot(rate(krwRate, "FX_KRW_PER_USD"), rate(jpyRate, "FX_JPY_PER_USD"),
                rate(phpRate, "FX_PHP_PER_USD"), Instant.EPOCH);
        live = !appId.isBlank();
        if (maxAge.isZero() || maxAge.isNegative()) {
            throw new IllegalArgumentException("FX_MAX_AGE must be positive");
        }
        this.maxAge = maxAge;
    }

    public Optional<BigDecimal> usd(long krw) {
        return current().flatMap(snapshot -> Optional.ofNullable(snapshot.krwPerUsd()))
                .map(rate -> toUsd(BigDecimal.valueOf(krw), rate));
    }

    public PriceDisplay display(long krw, String currency) {
        return displayQuote(currency).price(krw);
    }

    public Optional<RegistrationRate> registrationRate() {
        return current().filter(snapshot -> snapshot.krwPerUsd() != null).map(snapshot -> new RegistrationRate(
                "KRW", "USD", BigDecimal.ONE.divide(snapshot.krwPerUsd(), 18, RoundingMode.HALF_UP)
                        .stripTrailingZeros().toPlainString(),
                snapshot.publishedAt().equals(Instant.EPOCH) ? null
                        : LocalDateTime.ofInstant(snapshot.publishedAt(), ZoneId.of("Asia/Seoul"))));
    }

    public java.util.List<RegistrationRate> registrationRates() {
        return current().filter(s -> s.krwPerUsd() != null).map(s -> {
            var at = s.publishedAt().equals(Instant.EPOCH) ? null
                    : LocalDateTime.ofInstant(s.publishedAt(), ZoneId.of("Asia/Seoul"));
            var result = new java.util.ArrayList<RegistrationRate>();
            result.add(new RegistrationRate("KRW", "USD", BigDecimal.ONE.divide(s.krwPerUsd(), 18, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString(), at));
            if (s.jpyPerUsd() != null) result.add(new RegistrationRate("KRW", "JPY", s.jpyPerUsd().divide(s.krwPerUsd(), 18, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString(), at));
            if (s.phpPerUsd() != null) result.add(new RegistrationRate("KRW", "PHP", s.phpPerUsd().divide(s.krwPerUsd(), 18, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString(), at));
            return java.util.List.copyOf(result);
        }).orElse(java.util.List.of());
    }

    public record RegistrationRate(String baseCurrency, String quoteCurrency, String rate, LocalDateTime asOf) {}

    public DisplayQuote displayQuote(String currency) {
        Snapshot snapshot = current().orElse(null);
        if (snapshot != null && snapshot.krwPerUsd() != null) {
            if ("USD".equals(currency)) {
                return new DisplayQuote("USD", BigDecimal.ONE, snapshot.krwPerUsd(), 2);
            }
            if ("JPY".equals(currency) && snapshot.jpyPerUsd() != null) {
                return new DisplayQuote("JPY", snapshot.jpyPerUsd(), snapshot.krwPerUsd(), 0);
            }
            if ("PHP".equals(currency) && snapshot.phpPerUsd() != null) {
                return new DisplayQuote("PHP", snapshot.phpPerUsd(), snapshot.krwPerUsd(), 2);
            }
        }
        return new DisplayQuote("KRW", BigDecimal.ONE, BigDecimal.ONE, 0);
    }

    public record DisplayQuote(String currency, BigDecimal multiplier, BigDecimal divisor, int scale) {
        public PriceDisplay price(Number krw) {
            if (krw == null) {
                return null;
            }
            return new PriceDisplay(currency, BigDecimal.valueOf(krw.longValue()).multiply(multiplier)
                    .divide(divisor, scale, RoundingMode.HALF_UP));
        }
    }

    synchronized void update(BigDecimal krw, BigDecimal jpy, BigDecimal php, Instant publishedAt) {
        Instant now = Instant.now();
        if (krw.signum() <= 0 || jpy.signum() <= 0
                || publishedAt.isAfter(now) || expired(publishedAt, now)) {
            throw new IllegalArgumentException("Invalid exchange rate snapshot");
        }
        if (latest == null || publishedAt.isAfter(latest.publishedAt())) {
            // Missing PHP must not disable the existing USD checkout or mix publication times.
            latest = new Snapshot(krw, jpy, php != null && php.signum() > 0 ? php : null, publishedAt);
        }
    }

    private Optional<Snapshot> current() {
        if (!live) {
            return Optional.of(configured);
        }
        return Optional.ofNullable(latest).filter(snapshot -> !expired(snapshot.publishedAt(), Instant.now()));
    }

    private boolean expired(Instant publishedAt, Instant now) {
        return Duration.between(publishedAt, now).compareTo(maxAge) >= 0;
    }

    private static BigDecimal toUsd(BigDecimal won, BigDecimal rate) {
        return won.divide(rate, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal rate(String value, String name) {
        if (value.isBlank()) {
            return null;
        }
        BigDecimal parsed = new BigDecimal(value.strip());
        if (parsed.signum() <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        return parsed;
    }

    private record Snapshot(BigDecimal krwPerUsd, BigDecimal jpyPerUsd, BigDecimal phpPerUsd, Instant publishedAt) {}
}
