package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProjectInquiryWriteIntegrationTest extends ProjectLifecycleTestSupport {
    @Test
    void fanAndArtistRoundTripWithSecretAccessIdempotencyAndNotifications() throws Exception {
        long project = saveProject("RECRUITING", 0);
        String fan = bearer(saveMember(MemberType.FAN));
        String stranger = bearer(saveMember(MemberType.FAN));
        String artist = owner(project);
        String create = json.writeValueAsString(Map.of("content", "배송은 언제인가요?", "secret", true));
        var request = post(PROJECTS + "/" + project + "/inquiries").header("Authorization", fan)
                .header("Idempotency-Key", "one").contentType(MediaType.APPLICATION_JSON).content(create);
        long inquiry = json.readTree(mvc.perform(request).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString()).at("/data/inquiryId").asLong();
        mvc.perform(get(PROJECTS + "/inquiries/me").header("Authorization", fan))
                .andExpect(jsonPath("$.data.content[0].category").value("PROJECT"));
        mvc.perform(post(PROJECTS + "/" + project + "/inquiries").header("Authorization", fan)
                .header("Idempotency-Key", "one").contentType(MediaType.APPLICATION_JSON).content(create))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.inquiryId").value(inquiry));
        mvc.perform(post(PROJECTS + "/" + project + "/inquiries").header("Authorization", fan)
                .header("Idempotency-Key", "one").contentType(MediaType.APPLICATION_JSON)
                .content("{\"content\":\"다른 질문\",\"secret\":true}")).andExpect(status().isConflict());
        mvc.perform(get(PROJECTS + "/" + project + "/inquiries").header("Authorization", stranger))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].content").isEmpty())
                .andExpect(jsonPath("$.data.content[0].writerNickname").isEmpty());
        mvc.perform(get(PROJECTS + "/" + project + "/inquiries").header("Authorization", artist))
                .andExpect(jsonPath("$.data.content[0].content").value("배송은 언제인가요?"));
        mvc.perform(get(PROJECTS + "/inquiries/" + inquiry).header("Authorization", stranger))
                .andExpect(status().isNotFound());
        mvc.perform(get(PROJECTS + "/inquiries/me").header("Authorization", fan))
                .andExpect(jsonPath("$.data.counts.WAITING").value(1));
        mvc.perform(get("/api/v1/artists/me/inquiries/" + inquiry).header("Authorization", fan))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/artists/me/inquiries/" + inquiry).header("Authorization",
                owner(saveProject("RECRUITING", 0)))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/artists/me/inquiries/" + inquiry).header("Authorization", artist))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(0));
        mvc.perform(get("/api/v1/artists/me/inquiries").header("Authorization",artist))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].preview").value("배송은 언제인가요?"));
        mvc.perform(get("/api/v1/artists/me/inquiries").header("Authorization",owner(saveProject("RECRUITING",0))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        String answer = json.writeValueAsString(Map.of("content", "다음 주에 발송합니다.", "expectedVersion", 0));
        mvc.perform(post("/api/v1/artists/me/inquiries/" + inquiry + "/answer").header("Authorization", artist)
                .contentType(MediaType.APPLICATION_JSON).content(answer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.delivery.inApp").value("STORED"));
        mvc.perform(post("/api/v1/artists/me/inquiries/" + inquiry + "/answer").header("Authorization", artist)
                .contentType(MediaType.APPLICATION_JSON).content(answer)).andExpect(status().isConflict());
        mvc.perform(get(PROJECTS + "/inquiries/" + inquiry).header("Authorization", fan))
                .andExpect(jsonPath("$.data.answer.content").value("다음 주에 발송합니다."));
        mvc.perform(get("/api/v1/artists/me/inquiries?status=ANSWERED&projectId=" + project)
                .header("Authorization", artist)).andExpect(jsonPath("$.data.counts.ANSWERED").value(1));
        assertThat(jdbc.queryForObject("select count(*) from notifications where target_type='PROJECT_INQUIRY' and target_id=?",
                Long.class, inquiry)).isEqualTo(2);
    }

}
