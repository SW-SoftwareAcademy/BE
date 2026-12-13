package com.jogakbo.domain.project;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProjectDeadlineIntegrationTest extends ProjectFeatureTestSupport {
    @Test void publicMixedAndFilteredListsUseUpcomingStageDeadlineAndPutEndedItemsLast()throws Exception {
        long recruiting=saveProject("RECRUITING",0),payment=saveProject("PAYMENT",0),production=saveProject("PRODUCTION",0),expired=saveProject("RECRUITING",0);
        String keyword="deadlineQA"+recruiting;
        jdbc.update("update projects set title=? where id in (?,?,?,?)",keyword,recruiting,payment,production,expired);
        var now=LocalDateTime.now();
        jdbc.update("update projects set funding_end_at=? where id=?",now.plusDays(2),recruiting);
        jdbc.update("update projects set funding_end_at=?,payment_deadline=?,payment_opened_at=? where id=?",now.minusDays(10),now.plusDays(16),now.minusDays(10),payment);
        jdbc.update("update projects set funding_end_at=?,created_at=? where id=?",now.minusDays(20),now.minusDays(1),production);
        jdbc.update("update projects set funding_end_at=?,created_at=? where id=?",now.minusDays(1),now.minusDays(2),expired);
        mvc.perform(get("/api/v1/projects").param("sort","DEADLINE").param("keyword",keyword))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].projectId").value(recruiting))
                .andExpect(jsonPath("$.data.content[1].projectId").value(payment))
                .andExpect(jsonPath("$.data.content[2].projectId").value(production)).andExpect(jsonPath("$.data.content[3].projectId").value(expired));
        mvc.perform(get("/api/v1/projects").param("status","RECRUITING").param("sort","DEADLINE").param("keyword",keyword))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].projectId").value(recruiting))
                .andExpect(jsonPath("$.data.content[1].projectId").value(expired));
    }
}
