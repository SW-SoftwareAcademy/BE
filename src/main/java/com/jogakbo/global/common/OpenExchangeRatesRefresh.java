package com.jogakbo.global.common;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.EnableScheduling;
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
class OpenExchangeRatesRefresh {
    private final String appId;
    private final RestClient client;
    private final ExchangeRates rates;

    OpenExchangeRatesRefresh(RestClient.Builder builder, ExchangeRates rates,
                             @Value("${app.exchange.open-exchange-rates-app-id}") String appId) {
        this.appId = appId.strip();
        this.rates = rates;
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
        client = builder.baseUrl("https://openexchangerates.org").requestFactory(factory).build();
    }

    @Scheduled(fixedDelayString = "${app.exchange.refresh-interval}")
    void refresh() {
        if (appId.isEmpty()) {
            return;
        }
        try {
            var result = client.get().uri(uri -> uri.path("/api/latest.json").queryParam("symbols", "KRW,JPY").build())
                    .header("Authorization", "Token " + appId).retrieve().body(Latest.class);
            if (result == null || !"USD".equals(result.base()) || result.timestamp() == null || result.rates() == null
                    || result.rates().get("KRW") == null || result.rates().get("JPY") == null) {
                throw new IllegalArgumentException("Incomplete USD exchange rate snapshot");
            }
            rates.update(result.rates().get("KRW"), result.rates().get("JPY"), Instant.ofEpochSecond(result.timestamp()));
        } catch (RestClientException | IllegalArgumentException | DateTimeException exception) {
            log.warn("Exchange rate refresh failed ({})", exception.getClass().getSimpleName());
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Latest(String base, Long timestamp, Map<String, BigDecimal> rates) {}
}
