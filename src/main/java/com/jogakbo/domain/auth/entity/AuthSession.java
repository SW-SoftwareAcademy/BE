package com.jogakbo.domain.auth.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Entity
@Table(name = "auth_sessions", indexes = @Index(name = "idx_auth_session_member", columnList = "memberId"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuthSession {
    @Id
    @Column(length = 36)
    private String id;
    @Column(nullable = false)
    private Long memberId;
    private LocalDateTime revokedAt;

    public static AuthSession create(Long memberId) {
        AuthSession session = new AuthSession();
        session.id = UUID.randomUUID().toString();
        session.memberId = memberId;
        return session;
    }

    public void revoke(LocalDateTime now) {
        if (revokedAt == null) revokedAt = now;
    }
}

