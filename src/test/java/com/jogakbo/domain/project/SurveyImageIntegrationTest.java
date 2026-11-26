package com.jogakbo.domain.project;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/surveys/{id}, /api/v1/artists/me/surveys/{id}: 굿즈 종류와 사진 파일 ID */
class SurveyImageIntegrationTest extends AppFeedbackTestSupport {
    @Test
    void 수요조사_상세는_굿즈_종류와_작가가_올린_사진의_파일_ID를_준다() throws Exception {
        long project = saveProject("RECRUITING", 0);
        long artist = artistOf(project);
        long artistMember = jdbc.queryForObject("SELECT member_id FROM artists WHERE id = ?", Long.class, artist);
        String key = UUID.randomUUID() + ".png";
        jdbc.update("""
                INSERT INTO files (uploader_id, purpose, original_name, storage_key, content_type, size_bytes, created_at)
                VALUES (?, 'PROJECT_IMAGE', 'goods.png', ?, 'image/png', 10, ?)
                """, artistMember, key, LocalDateTime.now());
        long fileId = jdbc.queryForObject("SELECT id FROM files WHERE storage_key = ?", Long.class, key);
        String own = "http://localhost/api/v1/files/" + key;
        String external = "https://picsum.photos/seed/jogakbo/400";
        long survey = survey(artist, "POSTCARD", List.of(own, external), LocalDateTime.now().plusDays(3));

        mvc.perform(get("/api/v1/surveys/{id}", survey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.goodsType").value("POSTCARD"))
                .andExpect(jsonPath("$.data.images", hasSize(2)))
                .andExpect(jsonPath("$.data.images[0].fileId").value((int) fileId))
                .andExpect(jsonPath("$.data.images[0].url").value(own))
                .andExpect(jsonPath("$.data.images[1].fileId").value(nullValue()))
                .andExpect(jsonPath("$.data.images[1].url").value(external));
        mvc.perform(get("/api/v1/artists/me/surveys/{id}", survey).header("Authorization", owner(project)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.goodsType").value("POSTCARD"))
                .andExpect(jsonPath("$.data.images[0].fileId").value((int) fileId))
                .andExpect(jsonPath("$.data.images[1].fileId").value(nullValue()));
    }
}
