package com.jogakbo.domain.participation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

@Component
class PortOneCheckoutClient {
    private final String storeId;
    private final String channelKey;
    private final String apiSecret;
    private final String webhookSecret;
    private final RestClient rest;

    PortOneCheckoutClient(@Value("${app.portone.store-id:}") String storeId,
                          @Value("${app.portone.channel-key:}") String channelKey,
                          @Value("${app.portone.api-secret:}") String apiSecret,
                          @Value("${app.portone.webhook-secret:}") String webhookSecret,
                          RestClient.Builder builder) {
        this.storeId = storeId;
        this.channelKey = channelKey;
        this.apiSecret = apiSecret;
        this.webhookSecret = webhookSecret;
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(60));
        rest = builder.baseUrl("https://api.portone.io").requestFactory(factory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "PortOne " + apiSecret).build();
    }

    String storeId() { return storeId; }
    String channelKey() { return channelKey; }
    String webhookSecret() { return webhookSecret; }

    void requireConfigured() {
        if (storeId.isBlank() || channelKey.isBlank() || apiSecret.isBlank() || webhookSecret.isBlank()) {
            throw unavailable();
        }
    }

    void register(String paymentId, int amount, String currency) {
        try {
            rest.post().uri("/payments/{paymentId}/pre-register", paymentId)
                    .header("Idempotency-Key", "\"" + paymentId + "\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("storeId", storeId, "totalAmount", amount, "currency", currency))
                    .retrieve().toBodilessEntity();
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    void cancelInvalidApproval(String paymentId) {
        try {
            rest.post().uri("/payments/{paymentId}/cancel", paymentId)
                    .header("Idempotency-Key", "\"cancel" + paymentId + "\"")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("storeId", storeId, "reason", "뱃표 결제 승인 조건 불일치"))
                    .retrieve().toBodilessEntity();
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    Optional<JsonNode> lookup(String paymentId) {
        try {
            return Optional.ofNullable(rest.get()
                    .uri(builder -> builder.path("/payments/{paymentId}").queryParam("storeId", storeId).build(paymentId))
                    .retrieve().body(JsonNode.class));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                return Optional.empty();
            }
            throw unavailable();
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private static CustomException unavailable() {
        return new CustomException(ParticipationErrorCode.CARD_PROVIDER_UNAVAILABLE);
    }
}
