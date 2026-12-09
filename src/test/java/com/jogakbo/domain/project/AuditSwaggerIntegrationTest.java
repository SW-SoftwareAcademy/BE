package com.jogakbo.domain.project;

import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuditSwaggerIntegrationTest extends ProjectFeatureTestSupport {
    @Test
    void documentsArtistReviewActionsInTheExistingAuditContract() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.AdminAuditLogItem.properties.actionType.enum",
                        hasItems("APPROVED", "REJECTED")));
    }
}
