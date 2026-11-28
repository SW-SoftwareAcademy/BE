package com.jogakbo.domain.participation.dto.response;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import static org.assertj.core.api.Assertions.assertThat;

class CardCheckoutLocaleTest {
    @ParameterizedTest
    @CsvSource({"KR,KO_KR", "JP,JA_JP", "US,EN_US", "PH,EN_US", "GB,EN_US", "jp,JA_JP", "XX,EN_US"})
    void mapsMemberCountryToSdkLocale(String country, CardCheckoutLocale expected) {
        assertThat(CardCheckoutLocale.forCountry(country)).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void legacyMissingCountryUsesEnglish(String country) {
        assertThat(CardCheckoutLocale.forCountry(country)).isEqualTo(CardCheckoutLocale.EN_US);
    }
}
