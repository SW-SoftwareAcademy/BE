package com.jogakbo.domain.notification.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/** 관리자가 공동제작 작가에게 보낸 운영 알림. 보낸 본문·대상·기준 시각을 고치지 않고 보존한다. */
@Entity
@Getter
@Table(name = "artist_operation_notices",
        indexes = @Index(name = "ix_artist_operation_notices_project", columnList = "project_id,sent_at,id"),
        uniqueConstraints = @UniqueConstraint(name = "uk_artist_operation_notices_actor_key", columnNames = {"actor_id", "key_hash"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ArtistOperationNotice {
    public enum Type { SHIPMENT_DELAY, PAYMENT_SHORTFALL, CUSTOM }
    public static final long FOLLOW_UP_HOURS = 48;

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "project_id", nullable = false, updatable = false)
    private Long projectId;
    @Column(nullable = false, updatable = false)
    private Long artistId;
    @Column(nullable = false, updatable = false)
    private Long artistMemberId;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "notice_type", nullable = false, updatable = false, length = 30)
    private Type type;
    @Column(nullable = false, updatable = false, length = 500)
    private String content;
    @Column(name = "actor_id", nullable = false, updatable = false)
    private Long actorId;
    @Column(nullable = false, updatable = false)
    private Long notificationId;
    private Long emailId;
    private Long auditLogId;
    @Column(name = "key_hash", updatable = false, length = 64)
    private String keyHash;
    @Column(nullable = false, updatable = false, length = 64)
    private String fingerprint;
    @Column(name = "sent_at", nullable = false, updatable = false)
    private LocalDateTime sentAt;
    @Column(updatable = false)
    private LocalDateTime followUpDueAt;

    public ArtistOperationNotice(Long projectId, Long artistId, Long artistMemberId, Type type, String content, Long actorId,
                                 Long notificationId, String keyHash, String fingerprint, LocalDateTime now) {
        this.projectId = projectId;
        this.artistId = artistId;
        this.artistMemberId = artistMemberId;
        this.type = type;
        this.content = content;
        this.actorId = actorId;
        this.notificationId = notificationId;
        this.keyHash = keyHash;
        this.fingerprint = fingerprint;
        this.sentAt = now;
        // 직접 쓰기 알림은 재확인 대상이 아니다(F3의 48시간 재주의는 발송 지연·결제 미달 안내).
        this.followUpDueAt = type == Type.CUSTOM ? null : now.plusHours(FOLLOW_UP_HOURS);
    }

    public void record(Long emailId, Long auditLogId) {
        this.emailId = emailId;
        this.auditLogId = auditLogId;
    }
}
