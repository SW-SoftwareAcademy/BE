package com.jogakbo.domain.report.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Entity
@Getter
@Table(name = "reports", uniqueConstraints = @UniqueConstraint(name = "uk_pending_report", columnNames = {"report_target_id", "reporter_id", "pending_slot"}),
        indexes = @Index(name = "ix_reports_target_status", columnList = "report_target_id,status,created_at,id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Report {
    public enum Status { RECEIVED, PROCESSED }
    public enum Reason { CHARACTER_THEFT, AI_GENERATED, OFF_PLATFORM_PAYMENT, FALSE_INFORMATION, OTHER }
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "report_target_id", nullable = false) private ReportTarget target;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "target_type", nullable = false, length = 10) private ReportTargetType targetType;
    private Long projectId;
    private Long artistId;
    @Column(nullable = false) private Long reporterId;
    @Column(nullable = false, length = 30) private String reporterNickname;
    @Column(nullable = false, length = 60) private String reason;
    @Column(length = 500) private String detail;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20) private Status status;
    private Integer pendingSlot;
    private Long resolutionId;
    @Column(length = 30) private String resultAction;
    private Long processedBy;
    private LocalDateTime processedAt;
    @Column(nullable = false, updatable = false) private LocalDateTime createdAt;

    public Report(ReportTarget target, Long reporterId, String reporterNickname, String reason, String detail) {
        this.target = target;
        this.targetType = target.getTargetType();
        this.projectId = targetType == ReportTargetType.PROJECT ? target.getTargetId() : null;
        this.artistId = target.getArtistId();
        this.reporterId = reporterId;
        this.reporterNickname = reporterNickname;
        this.reason = reason;
        this.detail = detail;
        this.status = Status.RECEIVED;
        this.pendingSlot = 1;
        this.createdAt = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    public void process(Long resolutionId, ReportAction action, Long actorId) {
        this.status = Status.PROCESSED;
        this.pendingSlot = null;
        this.resolutionId = resolutionId;
        this.resultAction = action.name();
        this.processedBy = actorId;
        this.processedAt = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }
}
