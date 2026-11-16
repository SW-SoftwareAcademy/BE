package com.jogakbo.domain.artist.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "artist_arrival_alerts",
        uniqueConstraints = @UniqueConstraint(name = "uk_artist_arrival_alerts",
                columnNames = {"member_id", "keyword_key"}),
        indexes = @Index(name = "idx_artist_arrival_alerts_keyword", columnList = "keyword_key,notified_at"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ArtistArrivalAlert {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long memberId;

    @Column(nullable = false, length = 30)
    private String keyword;

    @Column(nullable = false, length = 120)
    private byte[] keywordKey;

    private LocalDateTime notifiedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public ArtistArrivalAlert(Long memberId, String keyword, byte[] keywordKey) {
        this.memberId = memberId;
        this.keyword = keyword;
        this.keywordKey = keywordKey;
    }
}
