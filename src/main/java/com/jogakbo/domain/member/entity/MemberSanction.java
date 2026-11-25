package com.jogakbo.domain.member.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/** 관리자 계정 정지·해제와 기간 만료 복구의 불변 이력. 경고·인증 해제는 신고 처리 기록에서 읽는다. */
@Entity
@Getter
@Table(name = "member_sanctions",
        indexes = @Index(name = "ix_member_sanctions_member", columnList = "member_id,created_at,id"),
        uniqueConstraints = @UniqueConstraint(name = "uk_member_sanctions_actor_key", columnNames = {"actor_id", "key_hash"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberSanction {
    public enum Type { SUSPENSION, SUSPENSION_LIFTED, SUSPENSION_EXPIRED }
    public enum Duration { DAYS_7, DAYS_30, INDEFINITE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "sanction_type", nullable = false, updatable = false, length = 30)
    private Type type;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(updatable = false, length = 20)
    private Duration duration;
    @Column(updatable = false, length = 500)
    private String reason;
    @Column(updatable = false)
    private LocalDateTime suspendedUntil;
    /** 기간 만료 복구는 시스템 처리라 null. */
    @Column(name = "actor_id", updatable = false)
    private Long actorId;
    @Column(name = "key_hash", updatable = false, length = 64)
    private String keyHash;
    @Column(updatable = false, length = 64)
    private String fingerprint;
    private Long auditLogId;
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static MemberSanction suspension(Long memberId, Duration duration, String reason, LocalDateTime until,
                                            Long actorId, String keyHash, String fingerprint, LocalDateTime now) {
        var sanction = base(memberId, Type.SUSPENSION, actorId, now);
        sanction.duration = duration;
        sanction.reason = reason;
        sanction.suspendedUntil = until;
        sanction.keyHash = keyHash;
        sanction.fingerprint = fingerprint;
        return sanction;
    }

    public static MemberSanction lifted(Long memberId, Type type, Long actorId, LocalDateTime previousUntil, LocalDateTime now) {
        var sanction = base(memberId, type, actorId, now);
        sanction.suspendedUntil = previousUntil;
        return sanction;
    }

    private static MemberSanction base(Long memberId, Type type, Long actorId, LocalDateTime now) {
        var sanction = new MemberSanction();
        sanction.memberId = memberId;
        sanction.type = type;
        sanction.actorId = actorId;
        sanction.createdAt = now;
        return sanction;
    }

    public void recordAudit(Long auditLogId) { this.auditLogId = auditLogId; }
}
