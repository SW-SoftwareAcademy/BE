package com.jogakbo.domain.project.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "likes", uniqueConstraints = @UniqueConstraint(name = "uk_likes",
        columnNames = {"member_id", "target_type", "target_id"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectLike {
    public static final String TARGET_TYPE = "PROJECT";
    public static final String POST_TARGET_TYPE = "POST";
    public static final String REVIEW_TARGET_TYPE = "REVIEW";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long memberId;

    @Column(nullable = false, length = 10)
    private String targetType;

    @Column(nullable = false)
    private Long targetId;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public ProjectLike(Long memberId, Long projectId) {
        this(memberId, TARGET_TYPE, projectId);
    }

    public static ProjectLike forPost(Long memberId, Long postId) {
        return new ProjectLike(memberId, POST_TARGET_TYPE, postId);
    }

    public static ProjectLike forReview(Long memberId, Long reviewId) {
        return new ProjectLike(memberId, REVIEW_TARGET_TYPE, reviewId);
    }

    private ProjectLike(Long memberId, String targetType, Long targetId) {
        this.memberId = memberId;
        this.targetType = targetType;
        this.targetId = targetId;
    }
}
