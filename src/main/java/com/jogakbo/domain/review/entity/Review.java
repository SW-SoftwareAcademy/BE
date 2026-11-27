package com.jogakbo.domain.review.entity;

import com.jogakbo.domain.participation.entity.Participation;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Getter
@Entity
@jakarta.persistence.EntityListeners(com.jogakbo.domain.translation.service.TranslationEntityListener.class)
@Table(name = "reviews", uniqueConstraints = @UniqueConstraint(name = "uk_reviews_participation", columnNames = "participation_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Review {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "participation_id", nullable = false)
    private Participation participation;

    @Column(nullable = false, length = 20)
    private String goodsRating;
    @Column(nullable = false, length = 20)
    private String scheduleRating;
    @Column(nullable = false, length = 20)
    private String communicationRating;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;
    @Column(nullable = false)
    private int helpfulCount;
    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("false")
    private boolean hidden;

    public void hide() { hidden = true; }
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public void incrementHelpfulCount() { helpfulCount++; }
    public void decrementHelpfulCount() { helpfulCount = Math.max(0, helpfulCount - 1); }
}
