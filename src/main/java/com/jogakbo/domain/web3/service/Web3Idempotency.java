package com.jogakbo.domain.web3.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.web3.entity.Web3IdempotencyKey;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import com.jogakbo.domain.web3.repository.Web3IdempotencyKeyRepository;
import com.jogakbo.global.common.IdempotencyKeys;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * 돈이 움직이는 쓰기 요청의 중복 방지. 같은 회원 · 같은 키의 같은 요청은 첫 성공 응답을 돌려준다.
 * 실패한 요청은 기록을 지워 지갑 재로그인 뒤 같은 키로 다시 판단할 수 있게 한다.
 */
@Component
public class Web3Idempotency {
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9-]{8,128}");
    private static final Duration KEEP = Duration.ofHours(24);
    /** 서버가 처리 중에 멈춘 기록은 이 시간이 지나면 다시 처리한다(운영 거래 대기 상한보다 길다). */
    private static final Duration STALE = Duration.ofMinutes(3);

    private final Web3IdempotencyKeyRepository keys;
    private final ObjectMapper json;
    private final ObjectMapper reader;
    private final TransactionTemplate transaction;

    public Web3Idempotency(Web3IdempotencyKeyRepository keys, ObjectMapper json, PlatformTransactionManager manager) {
        this.keys = keys;
        this.json = json;
        this.reader = json.copy().disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE);
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setIsolationLevel(Isolation.READ_COMMITTED.value());
    }

    public <T> T execute(long memberId, String key, Class<T> type, List<?> request, Supplier<T> action) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new Web3Exception(Web3ErrorCode.INVALID, "Idempotency-Key 헤더(UUID)가 필요해요.");
        }
        Claim claim = claim(memberId, IdempotencyKeys.sha256(key), IdempotencyKeys.fingerprint(json, request.toArray()));
        if (claim.replay() != null) return read(claim.replay(), type);
        T result;
        try {
            result = action.get();
        } catch (RuntimeException failure) {
            transaction.executeWithoutResult(status -> keys.deleteById(claim.id()));
            throw failure;
        }
        String body = write(result);
        transaction.executeWithoutResult(status -> keys.findById(claim.id()).ifPresent(row -> row.complete(body)));
        return result;
    }

    private Claim claim(long memberId, String keyHash, String requestHash) {
        try {
            return transaction.execute(status -> {
                var now = LocalDateTime.now();
                var existing = keys.findLockedByMemberIdAndKeyHash(memberId, keyHash);
                if (existing.isEmpty()) {
                    return new Claim(keys.saveAndFlush(new Web3IdempotencyKey(memberId, keyHash, requestHash, now)).getId(), null);
                }
                var row = existing.get();
                boolean expired = row.getStartedAt().isBefore(now.minus(KEEP));
                if (!expired) {
                    if (!row.getRequestHash().equals(requestHash)) {
                        throw new Web3Exception(Web3ErrorCode.CONFLICT, "같은 Idempotency-Key를 다른 요청에 쓸 수 없어요.");
                    }
                    if (row.getResponseBody() != null) return new Claim(row.getId(), row.getResponseBody());
                    if (row.getStartedAt().isAfter(now.minus(STALE))) throw new Web3Exception(Web3ErrorCode.DUPLICATE);
                }
                row.restart(requestHash, now);
                return new Claim(row.getId(), null);
            });
        } catch (DataIntegrityViolationException | ConcurrencyFailureException race) {
            throw new Web3Exception(Web3ErrorCode.DUPLICATE);
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("응답을 저장하지 못했습니다.", exception);
        }
    }

    private <T> T read(String body, Class<T> type) {
        try {
            return reader.readValue(body, type);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("저장한 응답을 읽지 못했습니다.", exception);
        }
    }

    private record Claim(Long id, String replay) {}
}
