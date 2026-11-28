package com.jogakbo.domain.post.entity;

import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.List;

@Entity
@jakarta.persistence.EntityListeners(com.jogakbo.domain.translation.service.TranslationEntityListener.class)
@Getter
@Table(name = "posts", indexes = @Index(name = "idx_posts_artist_created", columnList = "artist_id,created_at,id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ArtistPost extends BaseTimeEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long artistId;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;
    @Column(length = 10)
    private String linkType;
    private Long linkedSurveyId;
    private Long linkedProjectId;
    @Column(nullable = false)
    private int likeCount;
    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("false")
    private boolean hidden;

    public void hide() { hidden = true; }
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> imageUrls;

    public ArtistPost(Long artistId, String content, Long projectId, List<String> images) {
        this.artistId = artistId;
        this.content = content;
        this.linkedProjectId = projectId;
        this.linkType = projectId == null ? null : "PROJECT";
        this.imageUrls = List.copyOf(images);
    }

    public void incrementLikeCount() {
        likeCount++;
    }

    public void decrementLikeCount() {
        if (likeCount > 0) likeCount--;
    }
}
