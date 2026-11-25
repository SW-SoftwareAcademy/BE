package com.jogakbo.domain.common.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;

@Entity
@Immutable
@Getter
@Table(name = "operation_audit_logs", indexes = @Index(name = "ix_operation_audit_time", columnList = "occurredAt,id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OperationAuditLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, updatable = false, length = 30) private String category;
    @Column(nullable = false, updatable = false, length = 60) private String actionType;
    @Column(nullable = false, updatable = false, length = 40) private String targetType;
    @Column(nullable = false, updatable = false) private Long targetId;
    @Column(nullable = false, updatable = false, length = 255) private String targetTitle;
    @Column(nullable = false, updatable = false) private Long actorId;
    @Column(nullable = false, updatable = false, length = 30) private String actorName;
    @Column(nullable = false, updatable = false, length = 500) private String summary;
    @Column(updatable = false, length = 1000) private String reason;
    @JdbcTypeCode(SqlTypes.JSON) @Column(name = "before_values", nullable = false, updatable = false)
    private Map<String, Object> beforeValues;
    @JdbcTypeCode(SqlTypes.JSON) @Column(name = "after_values", nullable = false, updatable = false)
    private Map<String, Object> afterValues;
    @Column(nullable = false, updatable = false) private LocalDateTime occurredAt;
    @JdbcTypeCode(SqlTypes.JSON) @Column(updatable = false)
    private Map<String, Object> notificationSummary;
    @JdbcTypeCode(SqlTypes.JSON) @Column(updatable = false)
    private Map<String, Object> refundSummary;

    public static OperationAuditLog moderation(String action, String targetType, Long targetId, String title,
                                               Long actorId, String actorName, String reason,
                                               Map<String, Object> before, Map<String, Object> after,
                                               Map<String, Object> notifications, Map<String, Object> refunds) {
        var log = settings(action, targetId, title, actorId, actorName, action, before, after);
        log.category = "REPORT";
        log.targetType = targetType;
        log.reason = reason;
        log.notificationSummary = Map.copyOf(notifications);
        log.refundSummary = refunds == null ? null : Map.copyOf(refunds);
        return log;
    }

    public static OperationAuditLog settings(String action, Long targetId, String title, Long actorId, String actorName,
                                            String summary, Map<String, Object> before, Map<String, Object> after) {
        var log = new OperationAuditLog();
        log.category = "SETTINGS";
        log.actionType = action;
        log.targetType = "OPERATION_POLICY";
        log.targetId = targetId;
        log.targetTitle = title;
        log.actorId = actorId;
        log.actorName = actorName;
        log.summary = summary;
        log.beforeValues = Map.copyOf(before);
        log.afterValues = Map.copyOf(after);
        log.occurredAt = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        return log;
    }
}
