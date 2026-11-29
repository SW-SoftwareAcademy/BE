package com.jogakbo.domain.project;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/artists/{id}/boats: 출항일과 마지막 발송일 */
class ArtistBoatDepartureIntegrationTest extends AppFeedbackTestSupport {
    @Test
    void 작가_나룻배는_수량과_별개인_금액_목표와_100을_넘는_달성률을_준다() throws Exception {
        long project = saveProject("RECRUITING", 0);
        jdbc.update("UPDATE projects SET goal_amount = 95000, goal_quantity = 30, current_quantity = 12 WHERE id = ?", project);
        open(project, LocalDateTime.now().plusDays(2));
        mvc.perform(get("/api/v1/artists/{id}/boats", artistOf(project)).param("status", "UPCOMING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.projectId == " + project + ")].goalAmount").value(contains(95000)))
                .andExpect(jsonPath("$.data.content[?(@.projectId == " + project + ")].fundedAmount").value(contains(126000)))
                .andExpect(jsonPath("$.data.content[?(@.projectId == " + project + ")].achievementRate").value(contains(133)));
    }

    @Test
    void 작가_나룻배는_출항일과_마지막_발송일을_준다() throws Exception {
        long project = saveProject("PRODUCTION", 0);
        long artist = artistOf(project);
        LocalDateTime departed = LocalDateTime.of(2026, 11, 10, 15, 0);
        LocalDateTime shippedJp = LocalDateTime.of(2026, 11, 20, 10, 0);
        LocalDateTime shippedUs = LocalDateTime.of(2026, 11, 22, 11, 0);
        jdbc.update("UPDATE projects SET departed_at = ?, production_completed_at = ?, sample_completed_at = ? WHERE id = ?",
                db(departed), db(departed), db(departed), project);
        destination(project, "JP", 6);
        destination(project, "US", 6);
        jdbc.update("UPDATE project_countries SET shipped_at = ? WHERE project_id = ? AND country_code = 'JP'", db(shippedJp), project);
        jdbc.update("UPDATE project_countries SET shipped_at = ? WHERE project_id = ? AND country_code = 'US'", db(shippedUs), project);

        mvc.perform(get("/api/v1/artists/{id}/boats", artist).param("status", "SAILING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.projectId == " + project + ")].departedAt").value(contains("2026-11-10T15:00:00")))
                .andExpect(jsonPath("$.data.content[?(@.projectId == " + project + ")].lastShippedAt").value(contains("2026-11-22T11:00:00")));
    }
}
