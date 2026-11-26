package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
@TestPropertySource(properties = "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:rankings;MODE=MySQL;DB_CLOSE_DELAY=-1}")
class RankingIntegrationTest extends ProjectLifecycleTestSupport {
    private static final String ARTISTS = "/api/v1/rankings/artists";
    private static final String PROJECTS_RANKING = "/api/v1/rankings/projects";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Value("${spring.jpa.properties.hibernate.jdbc.time_zone}") String jdbcTimeZone;

    @Test
    void returnsThePreviousWeekAndUsesSavedRanksAndTheViewersCountry() throws Exception {
        long first = artistId(saveProject("RECRUITING", 0));
        long second = artistId(saveProject("RECRUITING", 0));
        long third = artistId(saveProject("RECRUITING", 0));
        long hidden = artistId(saveProject("RECRUITING", 0));
        Member viewer = saveMember(MemberType.FAN);
        LocalDate monday = monday();
        Instant lastWeek = monday.minusDays(4).atStartOfDay(SEOUL).toInstant();

        follow(viewer, first, lastWeek);
        follow(saveMember(MemberType.FAN), first, lastWeek);
        follow(saveMember(MemberType.FAN), second, lastWeek);
        follow(saveMember(MemberType.FAN), third, lastWeek);
        follow(saveMember(MemberType.FAN), hidden, lastWeek);
        follow(saveMember(MemberType.FAN), third, monday.atStartOfDay(SEOUL).toInstant());
        jdbc.update("UPDATE members SET status = 'SUSPENDED' WHERE id = (SELECT member_id FROM artists WHERE id = ?)", hidden);

        long priorKey = monday.minusWeeks(1).atStartOfDay(SEOUL).toEpochSecond();
        String priorRanks = json.writeValueAsString(Map.of("JP", List.of(
                Map.of("targetId", second, "value", 5), Map.of("targetId", first, "value", 3))));
        jdbc.update("INSERT INTO ranking_snapshots (ranking_mode, window_key, current_rankings) VALUES (?, ?, ?)",
                "FOLLOWER_GROWTH", priorKey, priorRanks);

        mvc.perform(get(ARTISTS).header("Authorization", bearer(viewer)).param("size", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requestedCountryCode").value("JP"))
                .andExpect(jsonPath("$.data.appliedCountryCode").value("JP"))
                .andExpect(jsonPath("$.data.fallbackToAll").value(false))
                .andExpect(jsonPath("$.data.periodStart").value(monday.minusWeeks(1).toString()))
                .andExpect(jsonPath("$.data.periodEnd").value(monday.minusDays(1).toString()))
                .andExpect(jsonPath("$.data.rankings.length()").value(3))
                .andExpect(jsonPath("$.data.rankings[0].artist.artistId").value(first))
                .andExpect(jsonPath("$.data.rankings[0].rank").value(1))
                .andExpect(jsonPath("$.data.rankings[0].metricValue").value(2))
                .andExpect(jsonPath("$.data.rankings[0].following").value(true))
                .andExpect(jsonPath("$.data.rankings[0].changeType").value("UP"))
                .andExpect(jsonPath("$.data.rankings[0].changeValue").value(1))
                .andExpect(jsonPath("$.data.rankings[1].changeType").value("DOWN"))
                .andExpect(jsonPath("$.data.rankings[2].artist.artistId").value(third))
                .andExpect(jsonPath("$.data.rankings[2].changeType").value("NEW"))
                .andExpect(jsonPath("$.data.rankings[2].changeValue").value(nullValue()));

        jdbc.update("UPDATE members SET status = 'SUSPENDED' WHERE id = (SELECT member_id FROM artists WHERE id = ?)", first);
        mvc.perform(get(ARTISTS).param("countryCode", "JP").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fallbackToAll").value(true))
                .andExpect(jsonPath("$.data.appliedCountryCode").value("ALL"))
                .andExpect(jsonPath("$.data.rankings[0].artist.artistId").value(second))
                .andExpect(jsonPath("$.data.rankings[0].following").value(false));
    }

    @Test
    void ranksNewlyVerifiedArtistsAndActiveBoardingQuantities() throws Exception {
        long project = activeProject();
        long recent = artistId(project);
        long old = artistId(activeProject());
        Instant lastWeek = monday().minusDays(4).atStartOfDay(SEOUL).toInstant();
        jdbc.update("UPDATE artists SET is_verified = TRUE, verified_at = ? WHERE id = ?", jdbcTime(lastWeek), recent);
        jdbc.update("UPDATE artists SET is_verified = TRUE, verified_at = ? WHERE id = ?",
                jdbcTime(monday().minusDays(31).atStartOfDay(SEOUL).toInstant()), old);
        follow(saveMember(MemberType.FAN), recent, lastWeek);
        follow(saveMember(MemberType.FAN), old, lastWeek);
        boarding(project, saveMember(MemberType.FAN), 4, "BOARDING", Instant.now().minusSeconds(60));
        boarding(project, saveMember(MemberType.FAN), 20, "WAITING", Instant.now().minusSeconds(60));
        boarding(project, saveMember(MemberType.FAN), 30, "CANCELLED", Instant.now().minusSeconds(60));

        mvc.perform(get(ARTISTS).param("criteria", "NEW_ARTIST").param("countryCode", "PH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fallbackToAll").value(true))
                .andExpect(jsonPath("$.data.rankings.length()").value(1))
                .andExpect(jsonPath("$.data.rankings[0].artist.artistId").value(recent));
        mvc.perform(get(ARTISTS).param("criteria", "BOARDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requestedCountryCode").value("ALL"))
                .andExpect(jsonPath("$.data.rankings.length()").value(1))
                .andExpect(jsonPath("$.data.rankings[0].artist.artistId").value(recent))
                .andExpect(jsonPath("$.data.rankings[0].metricValue").value(4));
    }

    @Test
    void rejectsUnsupportedArtistRankingInputs() throws Exception {
        mvc.perform(get(ARTISTS).param("criteria", "POPULAR"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get(ARTISTS).param("countryCode", "ZZ"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get(ARTISTS).param("size", "101"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get(ARTISTS).param("criteria", "MONTHLY"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
    }

    @Test
    void fillsTheCountryRankingWithVisibleArtistsBelowTheOriginalTopHundred() throws Exception {
        Member viewer = saveMember(MemberType.FAN);
        Instant lastWeek = monday().minusDays(4).atStartOfDay(SEOUL).toInstant();
        List<Long> artists = new ArrayList<>();
        for (int index = 0; index < 103; index++) {
            long artistId = artistId(saveProject("RECRUITING", 0));
            follow(viewer, artistId, lastWeek);
            artists.add(artistId);
        }
        mvc.perform(get(ARTISTS).param("countryCode", "JP").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rankings.length()").value(100));

        jdbc.update("""
                UPDATE members SET status = 'SUSPENDED'
                WHERE id IN (SELECT member_id FROM artists WHERE id BETWEEN ? AND ?)
                """, artists.getFirst(), artists.get(99));
        mvc.perform(get(ARTISTS).param("countryCode", "JP").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fallbackToAll").value(false))
                .andExpect(jsonPath("$.data.appliedCountryCode").value("JP"))
                .andExpect(jsonPath("$.data.rankings[0].artist.artistId").value(artists.get(100)));
        mvc.perform(get(ARTISTS).param("countryCode", "JP").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rankings.length()").value(3))
                .andExpect(jsonPath("$.data.rankings[2].rank").value(3))
                .andExpect(jsonPath("$.data.rankings[2].artist.artistId").value(artists.getLast()));
    }

    @Test
    void ranksOpenProjectsByPeriodAndExcludesCancelledAndWaitingBoardings() throws Exception {
        long realtime = activeProject();
        long weekly = activeProject();
        long monthly = activeProject();
        long closed = activeProject();
        long hidden = activeProject();
        Member viewer = saveMember(MemberType.FAN);
        LocalDate today = LocalDate.now(SEOUL);
        Instant yesterday = today.minusDays(1).atStartOfDay(SEOUL).toInstant();
        Instant tenDaysAgo = today.minusDays(10).atStartOfDay(SEOUL).toInstant();
        Instant thirtyFiveDaysAgo = today.minusDays(35).atStartOfDay(SEOUL).toInstant();
        boarding(realtime, viewer, 20, "BOARDING", thirtyFiveDaysAgo);
        boarding(weekly, viewer, 7, "BOARDING", yesterday);
        boarding(monthly, viewer, 12, "BOARDING", tenDaysAgo);
        boarding(weekly, saveMember(MemberType.FAN), 50, "WAITING", yesterday);
        boarding(weekly, saveMember(MemberType.FAN), 60, "CANCELLED", yesterday);
        boarding(closed, viewer, 80, "BOARDING", yesterday);
        boarding(hidden, viewer, 90, "BOARDING", yesterday);
        jdbc.update("UPDATE projects SET funding_end_at = ? WHERE id = ?", jdbcTime(yesterday), closed);
        jdbc.update("UPDATE members SET status = 'SUSPENDED' WHERE id = (SELECT member_id FROM artists WHERE id = ?)", artistId(hidden));
        jdbc.update("UPDATE projects SET current_quantity = 7 WHERE id = ?", weekly);
        long oldSlot = Instant.now().minus(10, ChronoUnit.MINUTES).getEpochSecond();
        String priorRanks = json.writeValueAsString(Map.of("JP", List.of(
                Map.of("targetId", weekly, "value", 21), Map.of("targetId", realtime, "value", 20))));
        jdbc.update("INSERT INTO ranking_snapshots (ranking_mode, window_key, current_rankings) VALUES (?, ?, ?)",
                "REALTIME", oldSlot, priorRanks);

        mvc.perform(get(PROJECTS_RANKING).header("Authorization", bearer(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.period").value("REALTIME"))
                .andExpect(jsonPath("$.data.requestedCountryCode").value("JP"))
                .andExpect(jsonPath("$.data.appliedCountryCode").value("JP"))
                .andExpect(jsonPath("$.data.rankings.length()").value(3))
                .andExpect(jsonPath("$.data.rankings[0].project.projectId").value(realtime))
                .andExpect(jsonPath("$.data.rankings[0].project.achievementRate").isNumber())
                .andExpect(jsonPath("$.data.rankings[0].project.fundedAmount").isNumber())
                .andExpect(jsonPath("$.data.rankings[0].project.goalAmount").isNumber())
                .andExpect(jsonPath("$.data.rankings[0].changeType").value("UP"))
                .andExpect(jsonPath("$.data.rankings[0].changeValue").value(1))
                .andExpect(jsonPath("$.data.rankings[1].project.projectId").value(monthly))
                .andExpect(jsonPath("$.data.rankings[2].project.projectId").value(weekly));

        mvc.perform(get(PROJECTS_RANKING).param("period", "WEEKLY").param("countryCode", "JP"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fallbackToAll").value(true))
                .andExpect(jsonPath("$.data.appliedCountryCode").value("ALL"))
                .andExpect(jsonPath("$.data.rankings.length()").value(1))
                .andExpect(jsonPath("$.data.rankings[0].project.projectId").value(weekly))
                .andExpect(jsonPath("$.data.rankings[0].project.currentQuantity").value(7));
        mvc.perform(get(PROJECTS_RANKING).param("period", "MONTHLY").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rankings.length()").value(1))
                .andExpect(jsonPath("$.data.rankings[0].project.projectId").value(monthly));

        jdbc.update("UPDATE projects SET status = 'TAKEN_DOWN' WHERE id = ?", realtime);
        mvc.perform(get(PROJECTS_RANKING))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rankings.length()").value(2))
                .andExpect(jsonPath("$.data.rankings[0].project.projectId").value(monthly));
    }

    @Test
    void documentsBothPublicRankingEndpointsAndRejectsMistypedPeriods() throws Exception {
        mvc.perform(get(PROJECTS_RANKING).param("period", "FOLLOWER_GROWTH"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + ARTISTS + "'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['" + PROJECTS_RANKING + "'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['" + PROJECTS_RANKING + "'].get.parameters[0].schema.enum[0]").value("REALTIME"));
    }

    private static LocalDate monday() {
        return LocalDate.now(SEOUL).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private long artistId(long projectId) {
        return jdbc.queryForObject("SELECT artist_id FROM projects WHERE id = ?", Long.class, projectId);
    }

    private long activeProject() {
        long project = saveProject("RECRUITING", 0);
        Instant now = Instant.now();
        jdbc.update("UPDATE projects SET funding_start_at = ?, funding_end_at = ? WHERE id = ?",
                jdbcTime(now.minusSeconds(31_104_000)), jdbcTime(now.plusSeconds(86_400)), project);
        return project;
    }

    private void follow(Member fan, long artistId, Instant createdAt) {
        jdbc.update("""
                INSERT INTO artist_follows (member_id, artist_id, notify_new_project, notify_production_update, created_at)
                VALUES (?, ?, TRUE, TRUE, ?)
                """, fan.getId(), artistId, jdbcTime(createdAt));
    }

    private void boarding(long project, Member fan, int quantity, String status, Instant boardedAt) {
        jdbc.update("""
                INSERT INTO participations (project_id, member_id, participation_type, status, country_code,
                    quantity, payment_method_type, boarded_at, created_at, updated_at)
                VALUES (?, ?, 'BOARDING', ?, ?, ?, 'CARD', ?, ?, ?)
                """, project, fan.getId(), status, fan.getCountryCode(), quantity,
                jdbcTime(boardedAt), jdbcTime(boardedAt), jdbcTime(boardedAt));
    }

    private LocalDateTime jdbcTime(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneId.of(jdbcTimeZone));
    }
}
