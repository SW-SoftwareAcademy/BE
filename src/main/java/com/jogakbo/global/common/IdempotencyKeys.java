package com.jogakbo.global.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.global.exception.InvalidInputException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/** Idempotency-Key 원문 대신 SHA-256만 저장하고, 같은 요청인지 정규화한 본문 지문으로 비교한다. */
public final class IdempotencyKeys {
    private IdempotencyKeys() {}

    public static String hashKey(String key) {
        if (key == null) return null;
        if (key.isBlank() || key.length() > 128) throw new InvalidInputException("Idempotency-Key: 1~128자가 필요합니다.");
        return sha256(key);
    }

    public static String fingerprint(ObjectMapper json, Object... parts) {
        try {
            return sha256(json.writeValueAsString(List.of(parts)));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("요청 식별값을 만들지 못했습니다.", exception);
        }
    }

    public static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
