package com.jogakbo.domain.artist.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "artist_follows", uniqueConstraints =
        @UniqueConstraint(name = "uk_artist_follows", columnNames = {"member_id", "artist_id"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ArtistFollow {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long memberId;

    @Column(nullable = false)
    private Long artistId;

    @Column(nullable = false)
    @ColumnDefault("true")
    private boolean notifyNewProject;

    @Column(nullable = false)
    @ColumnDefault("true")
    private boolean notifyProductionUpdate;

    private LocalDateTime lastCheckedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public void updateNotifications(Boolean newProject, Boolean productionUpdate) {
        if (newProject != null) {
            notifyNewProject = newProject;
        }
        if (productionUpdate != null) {
            notifyProductionUpdate = productionUpdate;
        }
    }

    public static ArtistFollow create(Long memberId, Long artistId) {
        ArtistFollow follow = new ArtistFollow();
        follow.memberId = memberId;
        follow.artistId = artistId;
        follow.notifyNewProject = true;
        follow.notifyProductionUpdate = true;
        return follow;
    }
}
