package com.jogakbo.domain.auth.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "refresh_tokens", indexes = @Index(name = "idx_refresh_session", columnList = "sessionId"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken {
    @Id
    @Column(length = 64)
    private String tokenHash;
    @Column(nullable = false, length = 36)
    private String sessionId;
    @Column(nullable = false)
    private Long memberId;
    @Column(nullable = false)
    private LocalDateTime expiresAt;
    private LocalDateTime consumedAt;

    public static RefreshToken create(String hash, Long memberId, String sessionId, LocalDateTime expiresAt) {
        RefreshToken token = new RefreshToken();
        token.tokenHash = hash;
        token.sessionId = sessionId;
        token.memberId = memberId;
        token.expiresAt = expiresAt;
        return token;
    }

    public void consume(LocalDateTime now) { consumedAt = now; }
}
