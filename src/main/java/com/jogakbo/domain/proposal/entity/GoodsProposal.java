package com.jogakbo.domain.proposal.entity;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.project.dto.request.ProjectRegistration.GoodsType;
import com.jogakbo.global.common.BaseTimeEntity;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

@Getter
@Entity
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@jakarta.persistence.EntityListeners(com.jogakbo.domain.translation.service.TranslationEntityListener.class)
@Table(name = "goods_proposals", indexes = {
        @Index(name = "idx_goods_proposals_member", columnList = "member_id,created_at,id"),
        @Index(name = "idx_goods_proposals_artist", columnList = "artist_id,status,created_at,id")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_goods_proposal_survey", columnNames = "survey_id"),
        @UniqueConstraint(name = "uk_goods_proposal_project", columnNames = "project_id")
})
public class GoodsProposal extends BaseTimeEntity {
    public enum Status { SENT, OPENED_AS_SURVEY, OPENED_AS_PROJECT, DECLINED }
    public enum PriceRange { UNDER_5, FROM_5_TO_15, OVER_15 }
    public enum DeclineReason { SCHEDULE, SIMILAR_GOODS, UNSUITABLE_WORK, OTHER }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "artist_id", nullable = false)
    private Artist artist;

    @Column(length = 2)
    private String proposerCountryCode;

    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private GoodsType goodsType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reference_post_id")
    private ArtistPost referencePost;

    @Column(length = 100)
    private String referenceText;

    @Column(nullable = false, length = 200)
    private String message;

    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 20)
    private PriceRange priceRange;

    @Column(length = 3)
    private String priceCurrency;

    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private Status status;

    @Version
    @Column(nullable = false)
    private long version;

    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 30)
    private DeclineReason declineReason;

    private LocalDateTime respondedAt;

    private Long surveyId;
    private Long projectId;

    public GoodsProposal(Member member, Artist artist, GoodsType goodsType, ArtistPost referencePost,
                         String referenceText, String message, PriceRange priceRange) {
        this.member = member;
        this.artist = artist;
        this.proposerCountryCode = member.getCountryCode();
        this.goodsType = goodsType;
        this.referencePost = referencePost;
        this.referenceText = referenceText;
        this.message = message;
        this.priceRange = priceRange;
        this.priceCurrency = priceRange == null ? null : "USD";
        this.status = Status.SENT;
    }

    public void decline(DeclineReason reason, LocalDateTime now) {
        status = Status.DECLINED;
        declineReason = reason;
        respondedAt = now;
    }

    public void openAsSurvey(Long surveyId, LocalDateTime now) {
        status = Status.OPENED_AS_SURVEY;
        this.surveyId = surveyId;
        respondedAt = now;
    }

    public void openAsProject(Long projectId, LocalDateTime now) {
        status = Status.OPENED_AS_PROJECT;
        this.projectId = projectId;
        respondedAt = now;
    }

    public String referenceImageUrl() {
        if (referencePost == null || referencePost.getImageUrls() == null || referencePost.getImageUrls().isEmpty()) {
            return null;
        }
        return referencePost.getImageUrls().getFirst();
    }
}
