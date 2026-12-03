package com.jogakbo.global.common;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import static org.assertj.core.api.Assertions.assertThat;

class RegistrationExchangeRateTest {
    @Test
    void missingRatesAreNullAndConfiguredRatesHaveNoInventedObservationTime() {
        assertThat(new ExchangeRates("", "", "", "", Duration.ofHours(4)).registrationRate()).isEmpty();
        var rate = new ExchangeRates("1250", "", "", "", Duration.ofHours(4)).registrationRate().orElseThrow();
        assertThat(rate.rate()).isEqualTo("0.0008");
        assertThat(rate.asOf()).isNull();
    }

    @Test
    void exposesJpyAndPhpWithTheSameSnapshotAndOmitsUnavailableCurrencies() {
        var configured = new ExchangeRates("1250", "150", "50", "", Duration.ofHours(4));
        assertThat(configured.registrationRates()).extracting(ExchangeRates.RegistrationRate::quoteCurrency)
                .containsExactly("USD", "JPY", "PHP");
        assertThat(configured.registrationRates().get(1).rate()).isEqualTo("0.12");
        assertThat(configured.registrationRates().get(1).asOf()).isNull();
        assertThat(new ExchangeRates("1250", "", "", "", Duration.ofHours(4)).registrationRates()).hasSize(1);
        var live = new ExchangeRates("1250", "150", "", "test", Duration.ofHours(4));
        assertThat(live.registrationRates()).isEmpty();
        Instant published = Instant.now().minusSeconds(60);
        live.update(new BigDecimal("1250"), new BigDecimal("150"), null, published);
        assertThat(live.registrationRates()).hasSize(2);
        assertThat(live.registrationRates().get(0).asOf()).isEqualTo(live.registrationRates().get(1).asOf());
    }

    @Test
    void liveRatesUseThePublicationTimeAndAreUnavailableBeforeAValidSnapshot() {
        var rates = new ExchangeRates("1250", "150", "", "isolated-test", Duration.ofHours(4));
        assertThat(rates.registrationRate()).isEmpty();
        Instant published = Instant.now().minusSeconds(60);
        rates.update(new BigDecimal("1250"), new BigDecimal("150"), null, published);
        assertThat(rates.registrationRate().orElseThrow().asOf().atZone(java.time.ZoneId.of("Asia/Seoul")).toInstant())
                .isEqualTo(published);
    }
}
