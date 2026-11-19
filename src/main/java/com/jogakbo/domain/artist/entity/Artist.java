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
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OptimisticLock;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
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

    @OptimisticLock(excluded = true)
    @Column(nullable = false)
    @ColumnDefault("0")
    private int followerCount;

    @Column(length = 255)
    private String snsUrl;
    private LocalDateTime verifiedAt;

    @Version
    @ColumnDefault("0")
    private long version;

    public static Artist forMember(Member member) {
        Artist artist = new Artist();
        artist.member = member;
        return artist;
    }

    public void approve(ArtistRequest application, LocalDateTime now) {
        artistName = application.getArtistName();
        if (application.getRomanizedName() != null) romanizedName = application.getRomanizedName();
        if (application.getIntroduction() != null) introduction = application.getIntroduction();
        if (application.getGenres() != null) genres = application.getGenres();
        if (application.getChannels() != null) channels = application.getChannels();
        if (application.getSnsUrl() != null) snsUrl = application.getSnsUrl();
        verified = true;
        verifiedAt = now;
    }

    public List<String> genreCodes() {
        return genres == null || genres.isBlank() ? List.of() : List.of(genres.split(","));
    }

    public void updateProfile(String romanizedName, String introduction, String worldview, List<CharacterProfile> characters,
                              String genres, Channels channels, String profileImageUrl, String coverImageUrl) {
        this.romanizedName = romanizedName;
        this.introduction = introduction;
        this.worldview = worldview;
        this.characters = characters;
        this.genres = genres;
        this.channels = channels;
        this.profileImageUrl = profileImageUrl;
        this.coverImageUrl = coverImageUrl;
    }

    public void changeDisplayName(String name, String romanizedName) {
        artistName = name;
        this.romanizedName = romanizedName;
    }

    public void changeSnsUrl(String url) {
        snsUrl = url;
    }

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
