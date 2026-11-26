package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.settlement.service.SettlementCreator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.ArrayList;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminFeedbackContractIntegrationTest extends AppFeedbackTestSupport {
    @Autowired SettlementCreator creator;

    @Test void 결제_상세와_중첩_응답의_기존_키와_순서를_유지한다() throws Exception {
        long project = saveProject("PAYMENT", 0);
        long ticket = paidTicket(project, saveMember(MemberType.FAN), "JP", 1, "DEPARTURE_PENDING");
        long payment = jdbc.queryForObject("SELECT id FROM payments WHERE participation_id=?", Long.class, ticket);
        var detail = read("/api/v1/admin/payments/" + payment, admin());
        assertThat(keys(detail)).startsWith("paymentId", "participationId", "projectId", "version", "member", "method",
                "paymentStatus", "paymentNumber", "amounts", "charge", "paymentDeadline", "lastFailure", "attempts",
                "retryCount", "refund", "wallet", "ledger", "card", "retry", "lastFanNotificationAt", "refundQuote");
        assertThat(keys(detail.get("refund"))).containsExactly("status", "refundedAmount", "remainingAmount", "refundId");
        assertThat(keys(detail.get("amounts"))).containsExactly("itemAmount", "bundleShippingFee", "domesticShippingFee",
                "dutiesAndTaxes", "paymentProcessingFee", "totalAmount");
        assertThat(detail.get("amounts").get("totalAmount").asInt()).isEqualTo(11500);
        assertThat(detail.get("refund").get("status").isNull()).isTrue();
        assertThat(detail.get("projectTitle").asText()).isEqualTo("테스트 키링");
        assertThat(detail.get("countryCode").asText()).isEqualTo("JP");
        assertThat(detail.get("quantity").asInt()).isEqualTo(1);
        String admin=admin();
        var all=read("/api/v1/admin/payments?bucket=ALL",admin);
        var filtered=read("/api/v1/admin/payments?bucket=REFUND&keyword=missing-"+payment,admin);
        assertThat(filtered.get("content").isEmpty()).isTrue();
        assertThat(filtered.get("counts")).isEqualTo(all.get("counts"));
    }

    @Test void 정산_대기_상세의_기존_키와_소수_수수료를_유지한다() throws Exception {
        long project = saveProject("SHIPPED", 0);
        destination(project, "JP", 1);
        jdbc.update("UPDATE project_countries SET shipped_at=? WHERE project_id=?", db(java.time.LocalDateTime.now().minusDays(1)), project);
        paidTicket(project, saveMember(MemberType.FAN), "JP", 1, "SHIPPED");
        creator.repair(project);
        long settlement = jdbc.queryForObject("SELECT id FROM settlements WHERE project_id=?", Long.class, project);
        var detail = read("/api/v1/admin/settlements/" + settlement, admin());
        assertThat(keys(detail)).startsWith("settlementId", "projectId", "projectTitle", "status", "version", "grossAmount",
                "feeRate", "feeAmount", "netAmount", "card", "usdc", "bankAccount", "dueAt", "dueState", "hold",
                "paidQuantity", "unitPrice", "departedAt", "allCountriesShippedAt", "artist", "payoutAccount", "shipments",
                "ledgerReconciled", "allowedActions", "successfulPayoutCount");
        assertThat(detail.get("feeRate").decimalValue()).isEqualByComparingTo("0.1");
        assertThat(detail.get("bankAccount").isNull()).isTrue();
        assertThat(detail.has("thumbnailUrl")).isTrue();
        assertThat(detail.has("accountRequestedAt")).isTrue();
        assertThat(detail.has("accountRegisteredAt")).isTrue();
    }

    JsonNode read(String path, String token) throws Exception {
        return data(mvc.perform(get(path).header("Authorization", token)).andExpect(status().isOk()).andReturn());
    }
    static List<String> keys(JsonNode node) {
        var result = new ArrayList<String>(); node.fieldNames().forEachRemaining(result::add); return result;
    }
}
