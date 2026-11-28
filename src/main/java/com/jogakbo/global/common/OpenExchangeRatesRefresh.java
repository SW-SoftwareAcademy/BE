package com.jogakbo.global.common;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.TriggerContext;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@Component
@EnableScheduling
@Slf4j
class OpenExchangeRatesRefresh implements SchedulingConfigurer {
    private static final Duration FAILURE_RETRY_DELAY = Duration.ofMinutes(1);

    private final String appId;
    private final RestClient client;
    private final ExchangeRates rates;
    private final Duration refreshInterval;
    private int consecutiveFailures;

    OpenExchangeRatesRefresh(RestClient.Builder builder, ExchangeRates rates,
                             @Value("${app.exchange.open-exchange-rates-app-id}") String appId,
                             @Value("${app.exchange.refresh-interval}") Duration refreshInterval) {
        this.appId = appId.strip();
        this.rates = rates;
        if (refreshInterval.isNegative() || refreshInterval.isZero()) {
            throw new IllegalArgumentException("FX_REFRESH_INTERVAL must be positive");
        }
        this.refreshInterval = refreshInterval;
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(8));
        client = builder.baseUrl("https://openexchangerates.org").requestFactory(factory).build();
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar tasks) {
        if (!appId.isEmpty()) {
            tasks.addTriggerTask(this::refresh, this::nextRefresh);
        }
    }

    private Instant nextRefresh(TriggerContext context) {
        Instant lastCompletion = context.lastCompletion();
        if (lastCompletion == null) {
            return context.getClock().instant();
        }
        Duration delay = consecutiveFailures == 1 && FAILURE_RETRY_DELAY.compareTo(refreshInterval) < 0
                ? FAILURE_RETRY_DELAY : refreshInterval;
        return lastCompletion.plus(delay);
    }

    void refresh() {
        try {
            var result = client.get().uri(uri -> uri.path("/api/latest.json").queryParam("symbols", "KRW,JPY,PHP").build())
                    .header("Authorization", "Token " + appId).retrieve().body(Latest.class);
            if (result == null || !"USD".equals(result.base()) || result.timestamp() == null || result.rates() == null
                    || result.rates().get("KRW") == null || result.rates().get("JPY") == null) {
                throw new IllegalArgumentException("Incomplete USD exchange rate snapshot");
            }
            Instant publishedAt = Instant.ofEpochSecond(result.timestamp());
            var php = result.rates().get("PHP");
            rates.update(result.rates().get("KRW"), result.rates().get("JPY"), php, publishedAt);
            if (php == null || php.signum() <= 0) {
                log.warn("PHP exchange rate unavailable; PHP display falls back to KRW");
            }
            consecutiveFailures = 0;
            log.info("Exchange rates refreshed (published at {})", publishedAt);
        } catch (RestClientException | IllegalArgumentException | DateTimeException exception) {
            consecutiveFailures = Math.min(consecutiveFailures + 1, 2);
            Throwable cause = exception instanceof RestClientException restException
                    ? restException.getMostSpecificCause() : exception;
            log.warn("Exchange rate refresh failed ({})", cause.getClass().getSimpleName());
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Latest(String base, Long timestamp, Map<String, BigDecimal> rates) {}
}
