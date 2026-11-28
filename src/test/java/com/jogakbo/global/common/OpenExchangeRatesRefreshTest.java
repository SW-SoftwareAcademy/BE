package com.jogakbo.global.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.SimpleTriggerContext;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Queue;

import static java.nio.charset.StandardCharsets.UTF_8;

import static org.assertj.core.api.Assertions.assertThat;

class OpenExchangeRatesRefreshTest {
    private static final String URL = "https://openexchangerates.org/api/latest.json?symbols=KRW,JPY,PHP";
    private static final Duration REFRESH_INTERVAL = Duration.ofHours(1);

    @Test
    void refreshesDisplayAndNewQuoteTogetherAndKeepsLatestValidRatesAfterFailure() {
        var rates = new ExchangeRates("1000", "100", "50", "test-id", Duration.ofHours(4));
        Queue<MockClientHttpResponse> responses = new ArrayDeque<>();
        var refresh = new OpenExchangeRatesRefresh(mockClient(responses), rates, "test-id", REFRESH_INTERVAL);
        long timestamp = Instant.now().minusSeconds(60).getEpochSecond();

        assertThat(rates.usd(12000)).isEmpty();
        responses.add(quote(timestamp, 1200, 150));
        refresh.refresh();
        assertThat(rates.usd(12000).orElseThrow()).isEqualByComparingTo("10.00");
        assertThat(rates.display(12000, "JPY").amount()).isEqualByComparingTo("1500");
        assertThat(rates.display(12000, "PHP").amount()).isEqualByComparingTo("585.00");

        responses.add(quote(timestamp + 1, 1500, 160));
        refresh.refresh();
        responses.add(quote(timestamp, 1300, 140));
        refresh.refresh();
        responses.add(new MockClientHttpResponse(new byte[0], HttpStatus.TOO_MANY_REQUESTS));
        refresh.refresh();
        assertThat(rates.usd(12000).orElseThrow()).isEqualByComparingTo("8.00");
        assertThat(rates.display(12000, "JPY").amount()).isEqualByComparingTo("1280");
        assertThat(rates.display(12000, "PHP").amount()).isEqualByComparingTo("468.00");
        assertThat(rates.display(12000, "KRW").amount()).isEqualByComparingTo("12000");
        assertThat(responses).isEmpty();
    }

    @Test
    void rejectsStaleProviderQuotesAndOnlyUsesConfiguredRatesInManualMode() {
        var rates = new ExchangeRates("1000", "100", "50", "test-id", Duration.ofHours(4));
        Queue<MockClientHttpResponse> responses = new ArrayDeque<>();
        var refresh = new OpenExchangeRatesRefresh(mockClient(responses), rates, "test-id", REFRESH_INTERVAL);
        responses.add(quote(Instant.now().minus(Duration.ofHours(5)).getEpochSecond(), 1200, 150));
        refresh.refresh();
        assertThat(rates.usd(12000)).isEmpty();
        assertThat(rates.display(12000, "USD").currency()).isEqualTo("KRW");

        var manual = new ExchangeRates("1000", "100", "50", "", Duration.ofHours(4));
        var manualTasks = new ScheduledTaskRegistrar();
        new OpenExchangeRatesRefresh(mockClient(responses), manual, "", REFRESH_INTERVAL).configureTasks(manualTasks);
        assertThat(manualTasks.getTriggerTaskList()).isEmpty();
        assertThat(manual.usd(12000).orElseThrow()).isEqualByComparingTo("12.00");
        assertThat(responses).isEmpty();
    }

    @Test
    void retriesFirstFailureSoonAndReturnsToNormalCadence() {
        var rates = new ExchangeRates("", "", "", "test-id", Duration.ofHours(4));
        Queue<MockClientHttpResponse> responses = new ArrayDeque<>();
        var refresh = new OpenExchangeRatesRefresh(mockClient(responses), rates, "test-id", REFRESH_INTERVAL);
        var registrar = new ScheduledTaskRegistrar();
        refresh.configureTasks(registrar);
        var task = registrar.getTriggerTaskList().getFirst();
        Instant completedAt = Instant.now();
        var context = new SimpleTriggerContext(Clock.fixed(completedAt, ZoneOffset.UTC));
        assertThat(task.getTrigger().nextExecution(context)).isEqualTo(completedAt);

        context.update(completedAt, completedAt, completedAt);
        responses.add(new MockClientHttpResponse(new byte[0], HttpStatus.SERVICE_UNAVAILABLE));
        task.getRunnable().run();
        assertThat(task.getTrigger().nextExecution(context)).isEqualTo(completedAt.plusSeconds(60));

        responses.add(new MockClientHttpResponse(new byte[0], HttpStatus.SERVICE_UNAVAILABLE));
        task.getRunnable().run();
        assertThat(task.getTrigger().nextExecution(context)).isEqualTo(completedAt.plus(REFRESH_INTERVAL));

        responses.add(quote(completedAt.minusSeconds(30).getEpochSecond(), 1200, 150));
        task.getRunnable().run();
        assertThat(rates.display(8000, "JPY")).isEqualTo(new PriceDisplay("JPY", java.math.BigDecimal.valueOf(1000)));
        assertThat(task.getTrigger().nextExecution(context)).isEqualTo(completedAt.plus(REFRESH_INTERVAL));
    }

    private static RestClient.Builder mockClient(Queue<MockClientHttpResponse> responses) {
        return RestClient.builder().requestInterceptor((request, body, execution) -> {
            assertThat(request.getURI().toString()).isEqualTo(URL);
            assertThat(request.getHeaders().getFirst("Authorization")).isEqualTo("Token test-id");
            return responses.remove();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ",\"PHP\":null", ",\"PHP\":0", ",\"PHP\":-1"})
    void missingOrInvalidPhpDoesNotDisableOtherDisplayCurrenciesOrUsdCheckout(String phpField) {
        var rates = new ExchangeRates("", "", "", "test-id", Duration.ofHours(4));
        Queue<MockClientHttpResponse> responses = new ArrayDeque<>();
        var refresh = new OpenExchangeRatesRefresh(mockClient(responses), rates, "test-id", REFRESH_INTERVAL);
        long published = Instant.now().minusSeconds(60).getEpochSecond();
        responses.add(quote(published, 1200, 150));
        refresh.refresh();
        assertThat(rates.display(12000, "PHP").currency()).isEqualTo("PHP");
        responses.add(jsonResponse("""
                {"base":"USD","timestamp":%d,"rates":{"KRW":1500,"JPY":160%s}}
                """.formatted(published + 1, phpField)));
        refresh.refresh();
        assertThat(rates.usd(12000).orElseThrow()).isEqualByComparingTo("8.00");
        assertThat(rates.display(12000, "JPY").amount()).isEqualByComparingTo("1280");
        assertThat(rates.display(12000, "PHP").currency()).isEqualTo("KRW");
        assertThat(rates.display(12000, "PHP").amount()).isEqualByComparingTo("12000");
        assertThat(responses).isEmpty();
    }

    private static MockClientHttpResponse jsonResponse(String json) {
        var response = new MockClientHttpResponse(json.getBytes(UTF_8), HttpStatus.OK);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return response;
    }

    private static MockClientHttpResponse quote(long timestamp, int krw, int jpy) {
        var response = new MockClientHttpResponse("""
                {"base":"USD","timestamp":%d,"rates":{"KRW":%d,"JPY":%d,"PHP":58.5}}
                """.formatted(timestamp, krw, jpy).getBytes(UTF_8), HttpStatus.OK);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return response;
    }
}
