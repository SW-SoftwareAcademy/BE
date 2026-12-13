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
                        hasItems("APPROVED", "REJECTED", "SHIPPING_POLICY_UPDATED", "COUNTRY_SUPPORT_CHANGED",
                                "MEMBER_SUSPENDED", "MEMBER_SUSPENSION_LIFTED", "MEMBER_MEMO_ADDED", "NO_ISSUE",
                                "WARN_ARTIST", "REVOKE_VERIFICATION", "HIDE_CONTENT", "TAKE_DOWN_PROJECT",
                                "ARTIST_NOTIFICATION_SENT", "BANK_PAYOUT_CONFIRMED", "SETTLEMENT_HELD",
                                "SETTLEMENT_HOLD_RELEASED", "PAYOUT_ACCOUNT_REQUESTED", "SUPPORT_ANSWERED",
                                "REFUND_ACCOUNT_REQUESTED", "BANK_REFUND_CONFIRMED")));
    }
}
