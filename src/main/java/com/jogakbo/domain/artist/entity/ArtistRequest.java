package com.jogakbo.domain.artist.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Getter
@Entity
@Table(name = "artist_requests", indexes = {
        @Index(name = "idx_artist_requests_member_type_status", columnList = "member_id,request_type,status,id"),
        @Index(name = "idx_artist_requests_type_status_created", columnList = "request_type,status,created_at,id")
})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ArtistRequest {
    public enum Type { APPLICATION, NAME_CHANGE, SNS_CHANGE }
    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, updatable = false)
    private Long memberId;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "request_type", nullable = false, updatable = false, length = 20)
    private Type type;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Status status;
    @Version
    private long version;
    @Column(length = 30)
    private String artistName;
    @Column(length = 50)
    private String romanizedName;
    @Column(length = 100)
    private String genres;
    @Column(columnDefinition = "TEXT")
    private String introduction;
    @JdbcTypeCode(SqlTypes.JSON)
    private Artist.Channels channels;
    @Column(length = 255)
    private String snsUrl;
    @Column(length = 255)
    private String portfolioUrl;
    @Column(length = 255)
    private String beforeValue;
    @Column(length = 50)
    private String beforeRomanizedName;
    @Column(length = 500)
    private String changeReason;
    @JdbcTypeCode(SqlTypes.JSON)
    private List<Long> portfolioFileIds;
    @Column(length = 20)
    private String verificationCode;
    @Column(nullable = false)
    private boolean verificationChecked;
    @Column(length = 100)
    private String rejectionTitle;
    @Column(length = 500)
    private String rejectionDescription;
    private Long reviewedBy;
    private LocalDateTime reviewedAt;
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static ArtistRequest application(Long memberId, String artistName, String romanizedName,
                                            String snsUrl, String portfolioUrl, List<Long> portfolioFileIds,
                                            String genres, String introduction, Artist.Channels channels) {
        ArtistRequest request = new ArtistRequest();
        request.memberId = memberId;
        request.type = Type.APPLICATION;
        request.status = Status.PENDING;
        request.artistName = artistName;
        request.romanizedName = romanizedName;
        request.snsUrl = snsUrl;
        request.portfolioUrl = portfolioUrl;
        request.portfolioFileIds = List.copyOf(portfolioFileIds);
        request.genres = genres;
        request.introduction = introduction;
        request.channels = channels;
        return request;
    }

    public List<Long> getPortfolioFileIds() {
        return portfolioFileIds == null ? List.of() : portfolioFileIds;
    }

    public static ArtistRequest nameChange(Artist artist, String name, String romanizedName) {
        ArtistRequest request = new ArtistRequest();
        request.memberId = artist.getMember().getId();
        request.type = Type.NAME_CHANGE;
        request.status = Status.PENDING;
        request.beforeValue = artist.getArtistName();
        request.beforeRomanizedName = artist.getRomanizedName();
        request.artistName = name;
        request.romanizedName = romanizedName;
        return request;
    }

    public List<String> genreCodes() {
        return genres == null || genres.isBlank() ? List.of() : List.of(genres.split(","));
    }

    public void refreshRomanizedNameBeforeChange(String currentRomanizedName) {
        if (Objects.equals(romanizedName, beforeRomanizedName)) {
            romanizedName = currentRomanizedName;
        }
        beforeRomanizedName = currentRomanizedName;
    }

    public String afterValue() {
        return type == Type.SNS_CHANGE ? snsUrl : artistName;
    }

    public void review(Status decision, Long adminId, LocalDateTime at, boolean snsChecked,
                       String title, String description) {
        status = decision;
        reviewedBy = adminId;
        reviewedAt = at;
        verificationChecked = snsChecked;
        rejectionTitle = title;
        rejectionDescription = description;
    }
}
