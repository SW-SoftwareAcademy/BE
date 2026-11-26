package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/participations/me, /{id}: 공동제작 금액 달성률 */
class TicketAmountIntegrationTest extends AppFeedbackTestSupport {
    @Test
    void 뱃표_목록과_상세는_공동제작_전체_금액_달성률을_준다() throws Exception {
        long project = saveProject("PAYMENT", 0);
        destination(project, "JP", 12);
        Member fan = saveMember(MemberType.FAN);
        long ticket = paidTicket(project, fan, "JP", 1, "DEPARTURE_PENDING");

        mvc.perform(get("/api/v1/participations/me").header("Authorization", bearer(fan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].project.achievementRate").value(40))
                .andExpect(jsonPath("$.data.content[0].project.fundedAmount").value(126000))
                .andExpect(jsonPath("$.data.content[0].project.goalAmount").value(315000));
        mvc.perform(get("/api/v1/participations/{id}", ticket).header("Authorization", bearer(fan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.project.achievementRate").value(40))
                .andExpect(jsonPath("$.data.project.fundedAmount").value(126000))
                .andExpect(jsonPath("$.data.project.goalAmount").value(315000));
    }
}
