package com.jogakbo.domain.auth.entity;

import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "email_verifications")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EmailVerification extends BaseTimeEntity {

    public static final int MAX_ATTEMPTS = 5;
    public static final Duration PROOF_TTL = Duration.ofMinutes(30);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 254, unique = true)
    private String email;

    @Column(nullable = false, length = 255)
    private String codeHash;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    private LocalDateTime lastSentAt;
    private LocalDateTime windowStartedAt;
    @Column(nullable = false)
    private int sentCount;

    public boolean isDailyLimitReached(LocalDateTime now) {
        return windowStartedAt != null && windowStartedAt.toLocalDate().equals(now.toLocalDate()) && sentCount >= 10;
    }

    public void issueCode(String codeHash, LocalDateTime now, LocalDateTime expiresAt) {
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
        this.lastSentAt = now;
        if (windowStartedAt == null || !windowStartedAt.toLocalDate().equals(now.toLocalDate())) {
            windowStartedAt = now.toLocalDate().atStartOfDay();
            sentCount = 0;
        }
        sentCount++;
        verifiedAt = null;
        consumedAt = null;
        invalidatedAt = null;
        failedAttempts = 0;
        proofHash = null;
    }

    private LocalDateTime verifiedAt;

    private LocalDateTime consumedAt;
    @Column(nullable = false)
    private int failedAttempts;
    private LocalDateTime invalidatedAt;

    public void recordFailure(LocalDateTime now) {
        if (++failedAttempts >= MAX_ATTEMPTS) {
            invalidatedAt = now;
            proofHash = null;
        }
    }
    @Column(length = 64)
    private String proofHash;

    public void issueProof(String proofHash, LocalDateTime now) {
        this.proofHash = proofHash;
        this.verifiedAt = now;
    }

    private EmailVerification(String email, String codeHash, LocalDateTime expiresAt) {
        this.email = email;
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
    }

    public static EmailVerification create(String email, String codeHash, LocalDateTime expiresAt) {
        return new EmailVerification(email, codeHash, expiresAt);
    }

    public void consume(LocalDateTime consumedAt) {
        this.consumedAt = consumedAt;
    }

    public boolean isCodeExpired(LocalDateTime now) {
        return !expiresAt.isAfter(now);
    }

    public boolean isProofExpired(LocalDateTime now) {
        return verifiedAt == null || !verifiedAt.plus(PROOF_TTL).isAfter(now);
    }
}
