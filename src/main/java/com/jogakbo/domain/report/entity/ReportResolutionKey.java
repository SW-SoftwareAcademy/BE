package com.jogakbo.domain.report.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@Table(name = "report_resolution_keys", uniqueConstraints = @UniqueConstraint(name = "uk_report_resolution_request_key", columnNames = {"actor_id", "key_hash"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReportResolutionKey {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private Long actorId;
    @Column(nullable = false, length = 64) private String keyHash;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "resolution_id", nullable = false) private ReportResolution resolution;

    public ReportResolutionKey(ReportResolution resolution, String keyHash) {
        this.actorId = resolution.getActorId();
        this.keyHash = keyHash;
        this.resolution = resolution;
    }
}
