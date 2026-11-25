package com.jogakbo.domain.report.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Entity
@Getter
@Table(name = "report_resolutions", uniqueConstraints = {
        @UniqueConstraint(name = "uk_resolution_fingerprint", columnNames = {"actor_id", "fingerprint"}),
        @UniqueConstraint(name = "uk_resolution_key", columnNames = {"actor_id", "key_hash"})})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReportResolution {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long actorId;
    @Column(nullable = false) private Long artistId;
    @Column(nullable = false) private Long reportTargetId;
    @Column(nullable = false, length = 64) private String fingerprint;
    @Column(length = 64) private String keyHash;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30) private ReportAction action;
    @Column(nullable = false, length = 500) private String reason;
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false) private List<Long> reportIds;
    private Long auditLogId;
    @Column(nullable = false) private LocalDateTime createdAt;

    public ReportResolution(Long actorId, Long artistId, Long target, String fingerprint, String keyHash,
                            ReportAction action, String reason, List<Long> ids) {
        this.actorId = actorId;
        this.artistId = artistId;
        this.reportTargetId = target;
        this.fingerprint = fingerprint;
        this.keyHash = keyHash;
        this.action = action;
        this.reason = reason;
        this.reportIds = List.copyOf(ids);
        this.createdAt = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    public void recordAudit(Long auditLogId) { this.auditLogId = auditLogId; }
}
