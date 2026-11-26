package com.jogakbo.domain.project.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "payment_reminders", uniqueConstraints = @UniqueConstraint(name = "uk_reminder_key", columnNames = {"actor_member_id", "key_hash"}),
        indexes = @Index(name = "ix_reminder_project_time", columnList = "project_id,sent_at"))
public class PaymentReminder {
    public static final int REMINDER_INTERVAL_HOURS=12;
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long projectId;
    @Column(nullable = false) private Long actorMemberId;
    @Column(nullable = false, length = 10) private String actorRole;
    private int recipientCount;
    private int recipientQuantity;
    @Column(nullable = false) private LocalDateTime sentAt;
    private LocalDateTime nextAvailableAt;
    @Column(length = 64) private String keyHash;
    @Column(nullable = false, length = 64) private String fingerprint;

    public PaymentReminder(Long projectId, Long actor, String role, int count, int quantity, LocalDateTime at, String key, String fingerprint, LocalDateTime previousNext) {
        this.projectId = projectId; actorMemberId = actor; actorRole = role; recipientCount = count;
        recipientQuantity = quantity; sentAt = at; keyHash = key; this.fingerprint = fingerprint;
        nextAvailableAt = count > 0 ? at.plusHours(REMINDER_INTERVAL_HOURS) : previousNext;
    }
}
