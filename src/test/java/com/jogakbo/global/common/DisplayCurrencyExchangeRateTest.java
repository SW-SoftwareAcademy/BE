package com.jogakbo.global.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class DisplayCurrencyExchangeRateTest {
    @ParameterizedTest
    @CsvSource({"KRW,12000,0", "USD,12.00,2", "JPY,1200,0", "PHP,702.00,2"})
    void supportsAllFourDisplayCurrencies(String currency, String expected, int scale) {
        var rates = new ExchangeRates("1000", "100", "58.5", "", Duration.ofHours(4));
        var display = rates.display(12000, currency);
        assertThat(display.currency()).isEqualTo(currency);
        assertThat(display.amount()).isEqualByComparingTo(expected);
        assertThat(display.amount().scale()).isEqualTo(scale);
        assertThat(rates.usd(12000).orElseThrow()).isEqualByComparingTo("12.00");
    }

    @Test
    void convertsPhpDirectlyFromWonWithoutRoundingTheIntermediateUsdAmount() {
        var rates = new ExchangeRates("1000", "100", "58.5", "", Duration.ofHours(4));
        assertThat(rates.usd(1).orElseThrow()).isEqualByComparingTo("0.00");
        assertThat(rates.display(1, "PHP").amount()).isEqualByComparingTo("0.06");
        assertThat(rates.display(0, "PHP").amount()).isEqualByComparingTo("0.00");
    }

    @Test
    void missingPhpOnlyFallsBackForPhpAndLiveModeNeverUsesConfiguredQuotes() {
        var manual = new ExchangeRates("1000", "100", "", "", Duration.ofHours(4));
        assertThat(manual.display(12000, "PHP")).isEqualTo(new PriceDisplay("KRW", new BigDecimal("12000")));
        assertThat(manual.display(12000, "JPY").currency()).isEqualTo("JPY");
        var live = new ExchangeRates("1000", "100", "58.5", "test-id", Duration.ofHours(4));
        assertThat(live.display(12000, "PHP").currency()).isEqualTo("KRW");
        assertThat(live.usd(12000)).isEmpty();
    }

    @Test
    void snapshotQuotesStayConsistentWhileNewRequestsUseTheNewPhpRate() {
        var rates = new ExchangeRates("", "", "", "test-id", Duration.ofHours(4));
        Instant published = Instant.now().minusSeconds(60);
        rates.update(new BigDecimal("1200"), new BigDecimal("150"), new BigDecimal("58.5"), published);
        var oldQuote = rates.displayQuote("PHP");
        rates.update(new BigDecimal("1500"), new BigDecimal("160"), new BigDecimal("60"), published.plusSeconds(1));
        assertThat(oldQuote.price(12000).amount()).isEqualByComparingTo("585.00");
        assertThat(rates.display(12000, "PHP").amount()).isEqualByComparingTo("480.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "not-a-rate"})
    void rejectsInvalidManualPhpConfiguration(String rate) {
        assertThatIllegalArgumentException().isThrownBy(
                () -> new ExchangeRates("1000", "100", rate, "", Duration.ofHours(4)));
    }
}
