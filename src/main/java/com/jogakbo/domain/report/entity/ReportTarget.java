package com.jogakbo.domain.report.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@Table(name = "report_targets", uniqueConstraints = @UniqueConstraint(name = "uk_report_target", columnNames = {"target_type", "target_id"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReportTarget {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20) private ReportTargetType targetType;
    @Column(nullable = false) private Long targetId;
    @Column(nullable = false) private Long artistId;
    @Column(nullable = false, length = 255) private String title;
    @Column(nullable = false) private long revision;

    public ReportTarget(ReportTargetType type, Long targetId, Long artistId, String title) {
        this.targetType = type;
        this.targetId = targetId;
        this.artistId = artistId;
        this.title = title;
    }

    public void changed() { revision++; }
}
