package com.jogakbo.domain.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "notifications", indexes = {
        @Index(name = "idx_notifications_member_created", columnList = "member_id,created_at,id"),
        @Index(name = "idx_notifications_member_unread", columnList = "member_id,is_read,id"),
        @Index(name = "idx_notifications_visible", columnList = "member_id,deleted_at,created_at,id")
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "notification_type", nullable = false, length = 40)
    private Type type;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 500)
    private String body;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 30)
    private TargetType targetType;

    private Long targetId;

    @Column(name = "is_read", nullable = false)
    private boolean read;

    private LocalDateTime readAt;
    private LocalDateTime deletedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public Notification(Long memberId, Type type, String title, String body, TargetType targetType, Long targetId) {
        this.memberId = memberId;
        this.type = type;
        this.title = title;
        this.body = body;
        this.targetType = targetType;
        this.targetId = targetId;
    }

    public enum Type {
        PAYMENT_REQUEST, RECRUIT_RESULT, ARTIST_UPDATE, PROPOSAL_RESULT, NEW_PROJECT, ARTIST_APPLICATION_RESULT,
        SURVEY, SURVEY_CLOSING, PROJECT_OPENED, SURVEY_RESULT, REPORT_RESULT, ARTIST_CHANGE_RESULT, ACCOUNT_NOTICE, OPERATION_NOTICE,
        SETTLEMENT_NOTICE, SUPPORT_ANSWER, REFUND_NOTICE, PROJECT_DEPARTED, PROJECT_INQUIRY, PROJECT_INQUIRY_ANSWER
    }

    public enum TargetType {
        PARTICIPATION, PROJECT, SURVEY, ARTIST, PROPOSAL, ARTIST_APPLICATION, SETTLEMENT, SUPPORT_INQUIRY, PAYOUT_ACCOUNT, PROJECT_INQUIRY
    }
}
