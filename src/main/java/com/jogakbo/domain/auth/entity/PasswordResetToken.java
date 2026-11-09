package com.jogakbo.domain.auth.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "password_reset_tokens", indexes = @Index(name = "idx_password_reset_member", columnList = "memberId"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PasswordResetToken {
    @Id @Column(length = 64)
    private String tokenHash;
    @Column(nullable = false)
    private Long memberId;
    @Column(nullable = false)
    private LocalDateTime expiresAt;
    private LocalDateTime consumedAt;
    private LocalDateTime invalidatedAt;

    public static PasswordResetToken create(String hash, Long memberId, LocalDateTime now) {
        PasswordResetToken token = new PasswordResetToken();
        token.tokenHash = hash;
        token.memberId = memberId;
        token.expiresAt = now.plusMinutes(30);
        return token;
    }

    public void invalidate(LocalDateTime now) { invalidatedAt = now; }
    public void consume(LocalDateTime now) { consumedAt = now; }
}

