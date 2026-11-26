package com.jogakbo.domain.report.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Entity
@Getter
@Table(name = "moderation_refund_work", uniqueConstraints = @UniqueConstraint(name = "uk_moderation_refund_project", columnNames = "project_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ModerationRefundWork {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long projectId;
    @Column(nullable = false) private Long actorId;
    @Column(nullable = false, length = 500) private String reason;
    @Column(nullable = false, length = 30) private String status;
    @Column(nullable = false) private LocalDateTime createdAt;

    public ModerationRefundWork(Long projectId, Long actorId, String reason) {
        this.projectId = projectId;
        this.actorId = actorId;
        this.reason = reason;
        this.status = "POLICY_PENDING";
        this.createdAt = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }

    /** 환불 진행 요약. POLICY_PENDING은 환불 정책 확정 전에 내려간 옛 작업이다. */
    public void updateStatus(String status) {
        this.status = status;
    }
}
