package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/projects: 수요조사 응답 인원·수량과 작가 ID */
class ProjectListFeedbackIntegrationTest extends AppFeedbackTestSupport {
    @Test
    void 공동제작_목록의_수요조사는_실제_응답_인원과_수량을_주고_모든_항목에_작가_ID가_있다() throws Exception {
        long project = saveProject("RECRUITING", 0);
        long artist = artistOf(project);
        open(project, LocalDateTime.now().plusDays(2));
        long survey = survey(artist, "POSTCARD", List.of(), LocalDateTime.now().plusDays(3));
        respond(survey, saveMember(MemberType.FAN), 4);
        respond(survey, saveMember(MemberType.FAN), 6);

        mvc.perform(get(PROJECTS).param("status", "SURVEY").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.surveyId == " + survey + ")].participantCount").value(contains(2)))
                .andExpect(jsonPath("$.data.content[?(@.surveyId == " + survey + ")].currentQuantity").value(contains(10)))
                .andExpect(jsonPath("$.data.content[?(@.surveyId == " + survey + ")].artistId").value(contains((int) artist)));
        mvc.perform(get(PROJECTS).param("status", "ALL").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.projectId == " + project + ")].artistId").value(contains((int) artist)));
    }
}
