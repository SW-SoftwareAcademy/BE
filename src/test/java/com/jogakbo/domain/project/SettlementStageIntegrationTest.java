package com.jogakbo.domain.project;
import org.junit.jupiter.api.Test;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SettlementStageIntegrationTest extends ProjectLifecycleTestSupport {
    @Test void settlementRowsKeepSettlementStatusAndExposeTheRealProjectStage() throws Exception {
        long project=saveProject("PAYMENT",0);
        mvc.perform(get("/api/v1/artists/me/settlements").header("Authorization",owner(project)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].status").value("NOT_SETTLED"))
                .andExpect(jsonPath("$.data.content[0].projectStatus").value("PAYMENT"))
                .andExpect(jsonPath("$.data.content[0].projectDisplayState").value("PAYMENT"));
    }
}
