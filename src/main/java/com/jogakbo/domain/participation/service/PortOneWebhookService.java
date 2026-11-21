package com.jogakbo.domain.participation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class PortOneWebhookService {
    private static final long TIMESTAMP_TOLERANCE_SECONDS = 300;
    private static final Set<String> PAYMENT_EVENTS = Set.of("Transaction.Paid", "Transaction.Failed", "Transaction.Cancelled");
    private final PortOneCheckoutClient portOne;
    private final CardCheckoutService checkout;
    private final ObjectMapper mapper;

    public void receive(String id, String timestamp, String signatures, byte[] body) {
        portOne.requireConfigured();
        if (!matchesSignature(id, timestamp, signatures, body)) {
            throw new CustomException(ParticipationErrorCode.INVALID_PAYMENT_WEBHOOK);
        }
        JsonNode event;
        try {
            event = mapper.readTree(body);
        } catch (IOException ex) {
            throw new InvalidInputException("포트원 결제 알림 본문이 올바르지 않습니다.");
        }
        if (event != null && PAYMENT_EVENTS.contains(event.path("type").asText())
                && portOne.storeId().equals(event.path("data").path("storeId").asText())) {
            checkout.synchronizeWebhook(event.path("data").path("paymentId").asText());
        }
    }

    private boolean matchesSignature(String id, String timestamp, String signatures, byte[] body) {
        if (id == null || id.isBlank() || timestamp == null || signatures == null) {
            return false;
        }
        try {
            long sentAt = Long.parseLong(timestamp);
            long now = Instant.now().getEpochSecond();
            if (sentAt < now - TIMESTAMP_TOLERANCE_SECONDS || sentAt > now + TIMESTAMP_TOLERANCE_SECONDS) {
                return false;
            }
            String secret = portOne.webhookSecret();
            if (secret.startsWith("whsec_")) {
                secret = secret.substring("whsec_".length());
            }
            var decoder = Base64.getDecoder();
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(decoder.decode(secret), "HmacSHA256"));
            mac.update((id + "." + timestamp + ".").getBytes(StandardCharsets.UTF_8));
            byte[] expected = Base64.getEncoder().encode(mac.doFinal(body));
            for (String signature : signatures.split(" ")) {
                if (signature.startsWith("v1,") && MessageDigest.isEqual(expected,
                        signature.substring(3).getBytes(StandardCharsets.US_ASCII))) {
                    return true;
                }
            }
            return false;
        } catch (IllegalArgumentException | GeneralSecurityException ex) {
            return false;
        }
    }
}
