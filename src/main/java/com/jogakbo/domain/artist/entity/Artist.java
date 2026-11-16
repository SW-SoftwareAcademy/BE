package com.jogakbo.domain.artist.entity;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.List;

@Getter
@Entity
@Table(name = "artists", uniqueConstraints = {
        @UniqueConstraint(name = "uk_artists_member", columnNames = "member_id"),
        @UniqueConstraint(name = "uk_artists_artist_name", columnNames = "artist_name")
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Artist extends BaseTimeEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Column(nullable = false, length = 30)
    private String artistName;

    @Column(length = 50)
    private String romanizedName;

    @Column(columnDefinition = "TEXT")
    private String introduction;

    @Column(columnDefinition = "TEXT")
    private String worldview;

    @Column(length = 100)
    private String genres;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<CharacterProfile> characters;

    @JdbcTypeCode(SqlTypes.JSON)
    private Channels channels;

    @Column(length = 500)
    private String profileImageUrl;

    @Column(length = 500)
    private String coverImageUrl;

    @Column(name = "is_verified", nullable = false)
    @ColumnDefault("false")
    private boolean verified;

    @Column(nullable = false)
    @ColumnDefault("0")
    private int followerCount;

    public void incrementFollowerCount() {
        followerCount++;
    }

    public void decrementFollowerCount() {
        followerCount = Math.max(0, followerCount - 1);
    }

    public record CharacterProfile(String name, String description) {}

    public record Channels(Channel discord, Channel kakaoOpenChat) {}

    public record Channel(String name, String url, Integer memberCount) {}
}
