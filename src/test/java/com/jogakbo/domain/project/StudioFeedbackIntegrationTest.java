package com.jogakbo.domain.project;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/artists/me/studio-items 다중 필터·마감순, GET /api/v1/artists/me/projects/{id} 발송 주소·다시 알리기 시각 */
class StudioFeedbackIntegrationTest extends AppFeedbackTestSupport {
    @Test
    void 주소가_없는_물류센터도_이름을_반환하고_미등록_나라는_destination이_null이다() throws Exception {
        long project = saveProject("PRODUCTION", 0);
        destination(project, "JP", 6);
        destination(project, "US", 6);
        destination(project, "PH", 6);
        jdbc.update("DELETE FROM shipping_hubs WHERE country_code IN ('JP', 'US', 'PH')");
        jdbc.update("INSERT INTO shipping_hubs (country_code, hub_name, address, updated_at) VALUES ('JP', '일본 물류센터', NULL, ?)",
                LocalDateTime.now());
        jdbc.update("INSERT INTO shipping_hubs (country_code, hub_name, address, updated_at) VALUES ('US', '미국 물류센터', '등록된 테스트 주소', ?)",
                LocalDateTime.now());

        mvc.perform(get("/api/v1/artists/me/projects/{id}", project).header("Authorization", owner(project)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countries[?(@.countryCode == 'JP')].destination.hubName").value(contains("일본 물류센터")))
                .andExpect(jsonPath("$.data.countries[?(@.countryCode == 'JP')].destination.address").value(contains(nullValue())))
                .andExpect(jsonPath("$.data.countries[?(@.countryCode == 'US')].destination.address").value(contains("등록된 테스트 주소")))
                .andExpect(jsonPath("$.data.countries[?(@.countryCode == 'PH')].destination").value(contains(nullValue())));
    }

    @Test
    void 작가_공방_목록은_여러_상태와_굿즈를_함께_거르고_마감이_가까운_순으로_정렬한다() throws Exception {
        long far = saveProject("RECRUITING", 0);
        long artist = artistOf(far);
        String token = owner(far);
        LocalDateTime now = LocalDateTime.now();
        open(far, now.plusDays(5));
        jdbc.update("UPDATE projects SET created_at = ? WHERE id = ?", now.minusDays(9), far);
        long near = project(artist, "STICKER", "RECRUITING", now.plusDays(2), now.minusDays(8));
        long making = project(artist, "POSTCARD", "PRODUCTION", now.minusDays(1), now.minusDays(7));
        long shipped = project(artist, "KEYRING", "SHIPPED", now.minusDays(20), now.minusDays(6));
        long survey = survey(artist, "POSTCARD", List.of(), now.plusDays(3));

        mvc.perform(get("/api/v1/artists/me/studio-items").header("Authorization", token)
                        .param("displayState", "RECRUITING,SURVEY").param("sort", "DEADLINE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) near, (int) survey, (int) far)))
                .andExpect(jsonPath("$.data.content[*].type").value(contains("PROJECT", "SURVEY", "PROJECT")))
                .andExpect(jsonPath("$.data.content[0].fundingEndAt").value(notNullValue()))
                .andExpect(jsonPath("$.data.content[1].fundingEndAt").doesNotExist());
        mvc.perform(get("/api/v1/artists/me/studio-items").header("Authorization", token)
                        .param("displayState", "RECRUITING").param("displayState", "ENDED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) shipped, (int) near, (int) far)));
        mvc.perform(get("/api/v1/artists/me/studio-items").header("Authorization", token)
                        .param("goodsType", "STICKER,POSTCARD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id").value(containsInAnyOrder((int) near, (int) making, (int) survey)));
        mvc.perform(get("/api/v1/artists/me/studio-items").header("Authorization", token).param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(5))
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) survey, (int) shipped)));
        mvc.perform(get("/api/v1/artists/me/studio-items").header("Authorization", token).param("sort", "OLDEST"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 작가_공동제작_상세는_나라별_물류센터와_다시_알리기_가능_시각을_준다() throws Exception {
        long project = saveProject("PAYMENT", 0);
        destination(project, "JP", 6);
        destination(project, "PH", 6);
        jdbc.update("DELETE FROM shipping_hubs WHERE country_code IN ('JP', 'PH')");
        jdbc.update("INSERT INTO shipping_hubs (country_code, hub_name, address, updated_at) VALUES ('JP', '일본 물류센터', '도쿄 테스트 주소 1-2-3', ?)",
                LocalDateTime.now());
        LocalDateTime sentAt = LocalDateTime.now().minusHours(1).withNano(0);
        jdbc.update("UPDATE projects SET payment_deadline = ?, payment_completed_at = NULL WHERE id = ?",
                LocalDateTime.now().plusDays(2), project);
        long actor = jdbc.queryForObject("SELECT a.member_id FROM artists a JOIN projects p ON p.artist_id = a.id WHERE p.id = ?",
                Long.class, project);
        jdbc.update("""
                INSERT INTO payment_reminders (project_id, actor_member_id, actor_role, recipient_count, recipient_quantity,
                                               sent_at, next_available_at, fingerprint)
                VALUES (?, ?, 'USER', 1, 1, ?, ?, 'test')
                """, project, actor, db(sentAt), db(sentAt.plusHours(12)));

        mvc.perform(get("/api/v1/artists/me/projects/{id}", project).header("Authorization", owner(project)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countries[?(@.countryCode == 'JP')].destination.hubName").value(contains("일본 물류센터")))
                .andExpect(jsonPath("$.data.countries[?(@.countryCode == 'JP')].destination.address").value(contains("도쿄 테스트 주소 1-2-3")))
                .andExpect(jsonPath("$.data.countries[?(@.countryCode == 'PH')].destination").value(contains(nullValue())))
                .andExpect(result -> assertThat(LocalDateTime.parse(json.readTree(result.getResponse().getContentAsString())
                        .at("/data/nextReminderAvailableAt").asText())).isEqualTo(sentAt.plusHours(12)));
    }
}
