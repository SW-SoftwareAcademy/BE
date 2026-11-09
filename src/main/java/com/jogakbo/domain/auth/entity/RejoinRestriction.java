package com.jogakbo.domain.auth.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "rejoin_restrictions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RejoinRestriction {
    @Id
    @Column(length = 64)
    private String fingerprint;
    @Column(nullable = false)
    private LocalDateTime restrictedUntil;

    public static RejoinRestriction create(String fingerprint, LocalDateTime withdrawnAt) {
        RejoinRestriction restriction = new RejoinRestriction();
        restriction.fingerprint = fingerprint;
        restriction.restrictedUntil = withdrawnAt.plusDays(7);
        return restriction;
    }
}

