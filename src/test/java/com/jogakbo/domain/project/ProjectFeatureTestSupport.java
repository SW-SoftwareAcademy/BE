package com.jogakbo.domain.project;

import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.UUID;

@SpringBootTest(properties = {
        "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:project_features;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${PROJECT_FEATURE_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${PROJECT_FEATURE_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=${PROJECT_FEATURE_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${PROJECT_FEATURE_TEST_DDL_AUTO:create-drop}",
        "logging.level.org.hibernate.SQL=OFF",
        "app.refunds.scheduling-enabled=false"
})
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc
abstract class ProjectFeatureTestSupport {
    static final String PROJECTS = "/api/v1/projects";
    static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 11, 1, 12, 0);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;
    @Value("${spring.datasource.driver-class-name}") String driverClass;

    long saveProject(String status, int likeCount) {
        Member artist = saveMember(MemberType.ARTIST);
        jdbc.update("""
                INSERT INTO artists (member_id, artist_name, follower_count, is_verified, created_at, updated_at)
                VALUES (?, ?, 0, true, ?, ?)
                """, artist.getId(), artist.getNickname(), CREATED_AT, CREATED_AT);
        long artistId = jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, artist.getId());
        jdbc.update("""
                INSERT INTO projects (artist_id, title, goods_type, status, goal_quantity, current_quantity,
                                      price_tiers, funding_start_at, funding_end_at, duties_included, like_count,
                                      created_at, updated_at)
                VALUES (?, '테스트 키링', 'KEYRING', ?, 30, 12, %s, ?, ?, true, ?, ?, ?)
                """.formatted(jsonParameter()), artistId, status, "[{\"fromQuantity\":1,\"unitPrice\":10500}]",
                CREATED_AT, CREATED_AT.plusDays(7), likeCount, CREATED_AT, CREATED_AT);
        return jdbc.queryForObject("SELECT id FROM projects WHERE artist_id = ?", Long.class, artistId);
    }

    Member saveMember(MemberType type) {
        String name = UUID.randomUUID().toString().substring(0, 18);
        Member member = Member.createLocal(name + "@example.test", "unused-password-hash", name, "JP", "ko");
        member.configureSignup(type, null);
        if (type == MemberType.ARTIST) {
            ReflectionTestUtils.setField(member, "artistStatus", ArtistStatus.APPROVED);
        }
        return members.saveAndFlush(member);
    }

    String bearer(Member member) {
        return "Bearer " + sessions.create(member).accessToken();
    }

    String jsonParameter() {
        return "org.h2.Driver".equals(driverClass) ? "? FORMAT JSON" : "CAST(? AS JSON)";
    }
}
