package com.jogakbo.domain.auth.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "google_signup_tokens")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GoogleSignupToken {
    @Id @Column(length = 64)
    private String tokenHash;
    @Column(nullable = false, length = 255)
    private String subject;
    @Column(nullable = false, length = 254)
    private String email;
    @Column(nullable = false)
    private LocalDateTime expiresAt;
    private LocalDateTime invalidatedAt;

    public static GoogleSignupToken create(String hash, String subject, String email) {
        GoogleSignupToken token = new GoogleSignupToken();
        token.tokenHash = hash;
        token.subject = subject;
        token.email = email;
        token.expiresAt = LocalDateTime.now().plusMinutes(10);
        return token;
    }

    public void invalidate() { if (invalidatedAt == null) invalidatedAt = LocalDateTime.now(); }
    public boolean isValid() { return invalidatedAt == null && expiresAt.isAfter(LocalDateTime.now()); }
}

