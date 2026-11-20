package com.jogakbo.domain.survey.entity;

import com.jogakbo.domain.member.entity.Member;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Objects;

@Getter
@Entity
@Table(name = "survey_responses",
        uniqueConstraints = @UniqueConstraint(name = "uk_survey_response_member", columnNames = {"survey_id", "member_id"}),
        indexes = @Index(name = "idx_survey_response_history", columnList = "member_id,responded_at,id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SurveyResponse {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "survey_id", nullable = false)
    private Survey survey;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @Column(length = 2, nullable = false)
    private String countryCode;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private LocalDateTime respondedAt;

    public SurveyResponse(Survey survey, Member member, int quantity, LocalDateTime now) {
        this.survey = survey;
        this.member = member;
        update(quantity, member.getCountryCode(), now);
    }

    public void update(int quantity, String countryCode, LocalDateTime now) {
        if (this.quantity == quantity && Objects.equals(this.countryCode, countryCode)) return;
        this.quantity = quantity;
        this.countryCode = countryCode;
        respondedAt = now;
    }
}
