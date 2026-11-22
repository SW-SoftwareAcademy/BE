package com.jogakbo.global.common;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Queue;

import static java.nio.charset.StandardCharsets.UTF_8;

import static org.assertj.core.api.Assertions.assertThat;

class OpenExchangeRatesRefreshTest {
    private static final String URL = "https://openexchangerates.org/api/latest.json?symbols=KRW,JPY";

    @Test
    void refreshesDisplayAndNewQuoteTogetherAndKeepsLatestValidRatesAfterFailure() {
        var rates = new ExchangeRates("1000", "100", "test-id", Duration.ofHours(4));
        Queue<MockClientHttpResponse> responses = new ArrayDeque<>();
        var refresh = new OpenExchangeRatesRefresh(mockClient(responses), rates, "test-id");
        long timestamp = Instant.now().minusSeconds(60).getEpochSecond();

        assertThat(rates.usd(12000)).isEmpty();
        responses.add(quote(timestamp, 1200, 150));
        refresh.refresh();
        assertThat(rates.usd(12000).orElseThrow()).isEqualByComparingTo("10.00");
        assertThat(rates.display(12000, "JPY").amount()).isEqualByComparingTo("1500");

        responses.add(quote(timestamp + 1, 1500, 160));
        refresh.refresh();
        responses.add(quote(timestamp, 1300, 140));
        refresh.refresh();
        responses.add(new MockClientHttpResponse(new byte[0], HttpStatus.TOO_MANY_REQUESTS));
        refresh.refresh();
        assertThat(rates.usd(12000).orElseThrow()).isEqualByComparingTo("8.00");
        assertThat(rates.display(12000, "JPY").amount()).isEqualByComparingTo("1280");
        assertThat(rates.display(12000, "KRW").amount()).isEqualByComparingTo("12000");
        assertThat(responses).isEmpty();
    }

    @Test
    void rejectsStaleProviderQuotesAndOnlyUsesConfiguredRatesInManualMode() {
        var rates = new ExchangeRates("1000", "100", "test-id", Duration.ofHours(4));
        Queue<MockClientHttpResponse> responses = new ArrayDeque<>();
        var refresh = new OpenExchangeRatesRefresh(mockClient(responses), rates, "test-id");
        responses.add(quote(Instant.now().minus(Duration.ofHours(5)).getEpochSecond(), 1200, 150));
        refresh.refresh();
        assertThat(rates.usd(12000)).isEmpty();
        assertThat(rates.display(12000, "USD").currency()).isEqualTo("KRW");

        var manual = new ExchangeRates("1000", "100", "", Duration.ofHours(4));
        new OpenExchangeRatesRefresh(mockClient(responses), manual, "").refresh();
        assertThat(manual.usd(12000).orElseThrow()).isEqualByComparingTo("12.00");
        assertThat(responses).isEmpty();
    }

    private static RestClient.Builder mockClient(Queue<MockClientHttpResponse> responses) {
        return RestClient.builder().requestInterceptor((request, body, execution) -> {
            assertThat(request.getURI().toString()).isEqualTo(URL);
            assertThat(request.getHeaders().getFirst("Authorization")).isEqualTo("Token test-id");
            return responses.remove();
        });
    }

    private static MockClientHttpResponse quote(long timestamp, int krw, int jpy) {
        var response = new MockClientHttpResponse("""
                {"base":"USD","timestamp":%d,"rates":{"KRW":%d,"JPY":%d}}
                """.formatted(timestamp, krw, jpy).getBytes(UTF_8), HttpStatus.OK);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return response;
    }
}
