package com.jogakbo.domain.project;

import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.survey.repository.SurveyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** 앱 팀 연동 피드백(2026-11-26) 검증용 공통 준비. */
abstract class AppFeedbackTestSupport extends ReportTestSupport {
    @Autowired ArtistRepository artists;
    @Autowired SurveyRepository surveys;
    @Value("${spring.jpa.properties.hibernate.jdbc.time_zone}") String jdbcTimeZone;

    /** 테스트 JVM 시각을 Hibernate가 같은 값으로 읽도록 DB 세션 시간대 값으로 바꾼다. */
    LocalDateTime db(LocalDateTime local) {
        return LocalDateTime.ofInstant(local.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.of(jdbcTimeZone));
    }

    long artistOf(long project) {
        return jdbc.queryForObject("SELECT artist_id FROM projects WHERE id = ?", Long.class, project);
    }

    void open(long project, LocalDateTime fundingEndAt) {
        jdbc.update("UPDATE projects SET funding_start_at = ?, funding_end_at = ? WHERE id = ?",
                LocalDateTime.now().minusDays(2), fundingEndAt, project);
    }

    long project(long artist, String goods, String status, LocalDateTime fundingEndAt, LocalDateTime createdAt) {
        jdbc.update("""
                INSERT INTO projects (artist_id, title, goods_type, status, goal_quantity, current_quantity, price_tiers,
                                      funding_start_at, funding_end_at, duties_included, like_count, created_at, updated_at)
                VALUES (?, ?, ?, ?, 30, 12, %s, ?, ?, true, 0, ?, ?)
                """.formatted(jsonParameter()), artist, goods + " 배", goods, status, "[{\"fromQuantity\":1,\"unitPrice\":10000}]",
                fundingEndAt.minusDays(10), fundingEndAt, createdAt, createdAt);
        return jdbc.queryForObject("SELECT max(id) FROM projects WHERE artist_id = ?", Long.class, artist);
    }

    long survey(long artist, String goods, List<String> imageUrls, LocalDateTime deadline) {
        String unique = UUID.randomUUID().toString();
        return surveys.save(Survey.open(artists.findById(artist).orElseThrow(), "수요조사 " + goods, goods, imageUrls,
                List.of(new Survey.PriceTier(1, 10000), new Survey.PriceTier(5, 8000)), 5, 300000,
                deadline, unique, unique)).getId();
    }

    void respond(long survey, Member fan, int quantity) {
        jdbc.update("INSERT INTO survey_responses (survey_id, member_id, country_code, quantity, responded_at) VALUES (?, ?, 'JP', ?, ?)",
                survey, fan.getId(), quantity, LocalDateTime.now());
    }
}
