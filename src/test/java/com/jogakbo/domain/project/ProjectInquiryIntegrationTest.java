package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProjectInquiryIntegrationTest extends ProjectFeatureTestSupport {
    private static final String INQUIRIES = PROJECTS + "/{projectId}/inquiries";

    @Test
    void hidesSecretContentAndAnswerFromGuestsAndOtherFans() throws Exception {
        long project = saveProject("RECRUITING", 0);
        var writer = saveMember(MemberType.FAN);
        var other = saveMember(MemberType.FAN);
        saveInquiry(project, writer.getId(), "비밀 문의 본문", true, "비밀 답변");
        saveInquiry(project, other.getId(), "공개 문의", false, "공개 답변");
        saveInquiry(saveProject("RECRUITING", 0), other.getId(), "다른 프로젝트", false, null);

        mvc.perform(get(INQUIRIES, project).param("size", "1").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].secret").value(true))
                .andExpect(jsonPath("$.data.content[0].mine").value(false))
                .andExpect(jsonPath("$.data.content[0].content").isEmpty())
                .andExpect(jsonPath("$.data.content[0].answer").isEmpty())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.pageInfo.totalPages").value(2));

        mvc.perform(get(INQUIRIES, project).header("Authorization", bearer(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].mine").value(true))
                .andExpect(jsonPath("$.data.content[0].content").value("공개 문의"))
                .andExpect(jsonPath("$.data.content[0].answer.content").value("공개 답변"))
                .andExpect(jsonPath("$.data.content[1].content").isEmpty())
                .andExpect(jsonPath("$.data.content[1].answer").isEmpty());

        mvc.perform(get(INQUIRIES, project).header("Authorization", bearer(writer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[1].mine").value(true))
                .andExpect(jsonPath("$.data.content[1].writerNickname").value(writer.getNickname()))
                .andExpect(jsonPath("$.data.content[1].content").value("비밀 문의 본문"))
                .andExpect(jsonPath("$.data.content[1].answer.content").value("비밀 답변"))
                .andExpect(jsonPath("$.data.content[1].answer.answeredAt").exists());
    }

    @Test
    void returnsMatchingCountsInTheDetailAndAWaitingInquiryHasNoAnswer() throws Exception {
        long project = saveProject("PAYMENT", 0);
        mvc.perform(get(INQUIRIES, project)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty());

        saveInquiry(project, saveMember(MemberType.FAN).getId(), "답변 대기", false, null);
        mvc.perform(get(INQUIRIES, project)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].status").value("WAITING"))
                .andExpect(jsonPath("$.data.content[0].answer").isEmpty())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));
        mvc.perform(get(PROJECTS + "/{id}", project)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inquiryCount").value(1));
    }

    @Test
    void validatesPagesAndRejectsMissingOrTakenDownProjects() throws Exception {
        long project = saveProject("RECRUITING", 0);
        long hidden = saveProject("TAKEN_DOWN", 0);
        mvc.perform(get(INQUIRIES, project).param("page", "-1"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        for (long id : new long[] { hidden, Long.MAX_VALUE }) {
            mvc.perform(get(INQUIRIES, id)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PROJECT404_01"));
        }
    }

    private void saveInquiry(long projectId, long memberId, String body, boolean secret, String answer) {
        jdbc.update("""
                INSERT INTO project_inquiries (project_id, member_id, content, is_secret, status,
                                               answer_content, answered_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, projectId, memberId, body, secret, answer == null ? "WAITING" : "ANSWERED", answer,
                answer == null ? null : CREATED_AT.plusHours(1), CREATED_AT);
    }
}
