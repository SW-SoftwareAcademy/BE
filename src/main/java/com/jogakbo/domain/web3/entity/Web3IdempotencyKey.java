package com.jogakbo.domain.web3.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 안전결제 쓰기 요청의 중복 방지. 키 원문 대신 SHA-256만 저장한다. 성공 응답만 다시 돌려준다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "web3_idempotency_keys",
        uniqueConstraints = @UniqueConstraint(name = "uk_web3_idempotency", columnNames = {"member_id", "key_hash"}))
public class Web3IdempotencyKey {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long memberId;
    @Column(nullable = false, length = 64)
    private String keyHash;
    @Column(nullable = false, length = 64)
    private String requestHash;
    /** 처리 중이면 null. */
    @Column(columnDefinition = "TEXT")
    private String responseBody;
    @Column(nullable = false)
    private LocalDateTime startedAt;

    public Web3IdempotencyKey(Long memberId, String keyHash, String requestHash, LocalDateTime at) {
        this.memberId = memberId;
        this.keyHash = keyHash;
        this.requestHash = requestHash;
        this.startedAt = at;
    }

    public void restart(String requestHash, LocalDateTime at) {
        this.requestHash = requestHash;
        this.responseBody = null;
        this.startedAt = at;
    }

    public void complete(String responseBody) {
        this.responseBody = responseBody;
    }
}
