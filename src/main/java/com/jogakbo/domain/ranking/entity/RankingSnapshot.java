package com.jogakbo.domain.ranking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Entity
@Table(name = "ranking_snapshots")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RankingSnapshot {
    @Id
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "ranking_mode", length = 20)
    private RankingMode mode;

    @Column(nullable = false)
    private long windowKey;

    @Column(nullable = false, columnDefinition = "LONGTEXT")
    private String currentRankings;

    @Column(columnDefinition = "LONGTEXT")
    private String previousRankings;
}
