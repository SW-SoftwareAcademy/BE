package com.jogakbo.domain.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "email_verification_quotas")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EmailVerificationQuota {
    @Id
    @Column(length = 254)
    private String email;
    private LocalDateTime windowStartedAt;
    @Column(nullable = false)
    private int sentCount;

    public boolean isLimited(LocalDateTime now) {
        return windowStartedAt != null && windowStartedAt.toLocalDate().equals(now.toLocalDate()) && sentCount >= 10;
    }

    public void recordSent(LocalDateTime now) {
        if (windowStartedAt == null || !windowStartedAt.toLocalDate().equals(now.toLocalDate())) {
            windowStartedAt = now.toLocalDate().atStartOfDay();
            sentCount = 0;
        }
        sentCount++;
    }
}
