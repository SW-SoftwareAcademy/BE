package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProjectUpdateIntegrationTest extends ProjectFeatureTestSupport {
    private static final String UPDATES = PROJECTS + "/{projectId}/updates";

    @Test
    void listsPublicUpdatesInStableNewestFirstOrderWithImages() throws Exception {
        long project = saveProject("PRODUCTION", 0);
        saveUpdate(project, "DEPARTED", "출항했어요", null, null, CREATED_AT);
        saveUpdate(project, "PRODUCTION_STARTED", "제작을 시작했어요", null, null, CREATED_AT.plusDays(1));
        saveUpdate(project, "ARTIST_NEWS", "샘플 소식", null, "[\"https://example.test/sample.png\"]",
                CREATED_AT.plusDays(1));
        saveUpdate(saveProject("PRODUCTION", 0), "ARTIST_NEWS", "다른 프로젝트", null, null, CREATED_AT.plusDays(2));

        mvc.perform(get(UPDATES, project)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updates.length()").value(3))
                .andExpect(jsonPath("$.data.updates[0].type").value("ARTIST_NEWS"))
                .andExpect(jsonPath("$.data.updates[0].title").value("샘플 소식"))
                .andExpect(jsonPath("$.data.updates[0].imageUrls[0]").value("https://example.test/sample.png"))
                .andExpect(jsonPath("$.data.updates[1].type").value("PRODUCTION_STARTED"))
                .andExpect(jsonPath("$.data.updates[2].type").value("DEPARTED"))
                .andExpect(jsonPath("$.data.updates[2].imageUrls").isEmpty());
    }

    @Test
    void doesNotUseAccountCountryAsProofOfParticipationForShippingUpdates() throws Exception {
        long project = saveProject("SHIPPED", 0);
        saveUpdate(project, "SHIPPED", "일본 배 발송", "JP", null, CREATED_AT);
        String token = bearer(saveMember(MemberType.FAN));
        mvc.perform(get(UPDATES, project)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updates").isEmpty());
        mvc.perform(get(UPDATES, project).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updates").isEmpty());
    }

    @Test
    void rejectsMissingOrTakenDownProjectsAndDocumentsPublicReadRoutes() throws Exception {
        long hidden = saveProject("TAKEN_DOWN", 0);
        saveUpdate(hidden, "ARTIST_NEWS", "내려간 소식", null, null, CREATED_AT);
        for (long id : new long[] { hidden, Long.MAX_VALUE }) {
            mvc.perform(get(UPDATES, id)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PROJECT404_01"));
        }
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + UPDATES + "'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['" + PROJECTS + "/{projectId}/inquiries'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['" + PROJECTS + "/{projectId}/like'].put.responses['401']").exists());
    }

    private void saveUpdate(long project, String type, String title, String country, String images, LocalDateTime time) {
        jdbc.update("""
                INSERT INTO project_updates (project_id, update_type, title, country_code, image_urls, created_at)
                VALUES (?, ?, ?, ?, %s, ?)
                """.formatted(jsonParameter()), project, type, title, country, images, time);
    }
}
