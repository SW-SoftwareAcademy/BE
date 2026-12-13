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
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(columnDefinition="JSON")
    private java.util.List<String> imageUrls;
    @Column(nullable = false)
    private int helpfulCount;
    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("false")
    private boolean hidden;

    public void hide() { hidden = true; }
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public void incrementHelpfulCount() { helpfulCount++; }
    public java.util.List<String> getImageUrls(){return java.util.Objects.requireNonNullElse(imageUrls,java.util.List.of());}
    public Review(Participation ticket,String goods,String schedule,String communication,String content,java.util.List<String> images){
        participation=ticket;goodsRating=goods;scheduleRating=schedule;communicationRating=communication;
        this.content=content;imageUrls=java.util.List.copyOf(images);createdAt=LocalDateTime.now();
    }
    public void decrementHelpfulCount() { helpfulCount = Math.max(0, helpfulCount - 1); }
}
