package com.jogakbo.domain.project;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class StudioDecisionIntegrationTest extends ProjectLifecycleTestSupport {
    @Test void decisionFilterCountsOnlyOwnedUnresolvedDecisionsAndRemovesResolvedOnes() throws Exception {
        long first=saveProject("FAILED",0),other=saveProject("FAILED",0),second=saveProject("FAILED",0);
        long artist=jdbc.queryForObject("select artist_id from projects where id=?",Long.class,first);
        jdbc.update("update projects set artist_id=? where id=?",artist,second);
        jdbc.update("update projects set failure_decision_pending_at=?,failure_reason='GOAL_NOT_REACHED' where id in (?,?)",LocalDateTime.now(),first,other);
        jdbc.update("update projects set failure_decision_pending_at=?,failure_reason='PAYMENT_INCOMPLETE' where id=?",LocalDateTime.now(),second);
        String token=owner(first);
        mvc.perform(get("/api/v1/artists/me/studio-items").header("Authorization",token).param("displayState","DECISION_REQUIRED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.counts.DECISION_REQUIRED").value(2)).andExpect(jsonPath("$.data.content[0].decisionRequired").value(true));
        jdbc.update("update projects set failure_decision_pending_at=null where id=?",second);
        mvc.perform(get("/api/v1/artists/me/studio-items").header("Authorization",token).param("displayState","DECISION_REQUIRED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(1)).andExpect(jsonPath("$.data.counts.DECISION_REQUIRED").value(1));
    }
}
