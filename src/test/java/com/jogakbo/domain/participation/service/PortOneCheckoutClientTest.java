package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PortOneCheckoutClientTest {
    @ParameterizedTest
    @ValueSource(strings = {"", "whsec_", "whsec_@@@", "whsec_Zml4dHVyZQ== whsec_Zml4dHVyZQ=="})
    void rejectsMissingOrMalformedWebhookSettingsBeforeOpeningCheckout(String secret) {
        var portOne = client(secret);

        assertThatThrownBy(portOne::requireConfigured).isInstanceOfSatisfying(CustomException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(ParticipationErrorCode.CARD_PROVIDER_UNAVAILABLE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"whsec_Zml4dHVyZQ==", "Zml4dHVyZQ=="})
    void loadsASingleWebhookSigningKey(String secret) {
        var portOne = client(secret);

        portOne.requireConfigured();
        assertThat(portOne.webhookSigningKey().getAlgorithm()).isEqualTo("HmacSHA256");
    }

    private static PortOneCheckoutClient client(String secret) {
        return new PortOneCheckoutClient("store-fixture", "channel-fixture", "api-fixture", secret, RestClient.builder());
    }
}
