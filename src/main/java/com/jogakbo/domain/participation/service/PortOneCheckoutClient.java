package com.jogakbo.domain.participation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.global.exception.CustomException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

@Component
@Slf4j
class PortOneCheckoutClient {
    private static final String WEBHOOK_SECRET_PREFIX = "whsec_";
    private final String storeId;
    private final String channelKey;
    private final String apiSecret;
    private final SecretKey webhookSigningKey;
    private final RestClient rest;
    private final RestClient receiptRest;

    PortOneCheckoutClient(@Value("${app.portone.store-id:}") String storeId,
                          @Value("${app.portone.channel-key:}") String channelKey,
                          @Value("${app.portone.api-secret:}") String apiSecret,
                          @Value("${app.portone.webhook-secret:}") String webhookSecret,
                          RestClient.Builder builder) {
        this.storeId = storeId;
        this.channelKey = channelKey;
        this.apiSecret = apiSecret;
        this.webhookSigningKey = decodeWebhookKey(webhookSecret);
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(60));
        rest = builder.baseUrl("https://api.portone.io").requestFactory(factory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "PortOne " + apiSecret).build();
        var receiptFactory = new JdkClientHttpRequestFactory(http);
        receiptFactory.setReadTimeout(Duration.ofSeconds(3));
        receiptRest = builder.requestFactory(receiptFactory).build();
    }

    String storeId() { return storeId; }
    String channelKey() { return channelKey; }
    SecretKey webhookSigningKey() { return webhookSigningKey; }

    void requireConfigured() {
        if (storeId.isBlank() || channelKey.isBlank() || apiSecret.isBlank() || webhookSigningKey == null) {
            throw unavailable();
        }
    }

    private static SecretKey decodeWebhookKey(String secret) {
        if (secret.isBlank()) {
            return null;
        }
        String encoded = secret.startsWith(WEBHOOK_SECRET_PREFIX) ? secret.substring(WEBHOOK_SECRET_PREFIX.length()) : secret;
        try {
            return new SecretKeySpec(Base64.getDecoder().decode(encoded), "HmacSHA256");
        } catch (IllegalArgumentException ignored) {
            log.warn("Invalid PORTONE_WEBHOOK_SECRET format");
            return null;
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
        return lookup(rest, paymentId);
    }

    Optional<JsonNode> lookupForReceipt(String paymentId) {
        if (storeId.isBlank() || channelKey.isBlank() || apiSecret.isBlank()) {
            return Optional.empty();
        }
        try {
            return lookup(receiptRest, paymentId);
        } catch (CustomException ignored) {
            return Optional.empty();
        }
    }

    private Optional<JsonNode> lookup(RestClient client, String paymentId) {
        try {
            return Optional.ofNullable(client.get()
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
