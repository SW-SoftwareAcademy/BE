package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.settlement.service.SettlementCreator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GET /api/v1/artists/me/settlements, /{id}, /api/v1/artists/me/dashboard: Map에서 타입으로 바꿔도 JSON 키가 같다. */
class ArtistTypedResponseIntegrationTest extends AppFeedbackTestSupport {
    @Autowired SettlementCreator creator;

    @Test
    void 정산_목록과_상세는_이전과_같은_키를_준다() throws Exception {
        long project = saveProject("SHIPPED", 0);
        destination(project, "JP", 3);
        jdbc.update("UPDATE project_countries SET shipped_at = ? WHERE project_id = ?", LocalDateTime.of(2026, 11, 14, 23, 59, 59), project);
        paidTicket(project, saveMember(MemberType.FAN), "JP", 1, "SHIPPED");
        creator.repair(project);
        long settlement = jdbc.queryForObject("SELECT id FROM settlements WHERE project_id = ?", Long.class, project);
        String token = owner(project);

        JsonNode page = data(get("/api/v1/artists/me/settlements"), token);
        assertThat(keys(page)).containsExactly("content", "pageInfo", "summary", "payoutDestination");
        assertThat(keys(page.get("content").get(0))).containsExactly("projectId", "settlementId", "title", "status",
                "netAmount", "departedAt", "bankPaidAt", "thumbnailUrl", "paidQuantity", "projectStatus", "projectDisplayState", "translation");
        assertThat(page.get("content").get(0).get("status").asText()).isEqualTo("WAITING");
        assertThat(keys(page.get("summary"))).containsExactly("waitingAmount", "completedAmountForMonth", "month",
                "waitingNetAmount", "completedThisMonthNetAmount");
        assertThat(keys(page.get("payoutDestination"))).containsExactly("bankAccountMasked", "walletAddressMasked", "walletStatus");
        assertThat(page.get("payoutDestination").get("walletStatus").asText()).isEqualTo("INTEGRATION_PENDING");

        JsonNode detail = data(get("/api/v1/artists/me/settlements/{id}", settlement), token);
        assertThat(keys(detail)).containsExactly("settlementId", "projectId", "projectTitle", "status", "version",
                "grossAmount", "feeRate", "feeAmount", "netAmount", "card", "usdc", "bankAccount", "dueAt", "dueState",
                "hold", "paidQuantity", "unitPrice", "departedAt", "allCountriesShippedAt", "translation");
        assertThat(keys(detail.get("card"))).containsExactly("grossAmount", "feeAmount", "netAmount", "paidAt", "paymentCount", "quantity");
        assertThat(keys(detail.get("usdc"))).containsExactly("grossAmount", "feeAmount", "netAmount", "payoutAmountUsdc",
                "payoutStatus", "status", "paidAt", "txHash", "paymentCount", "quantity");
        assertThat(detail.get("bankAccount").isNull()).isTrue();
        assertThat(detail.get("feeRate").decimalValue()).isEqualByComparingTo("0.1");
    }

    @Test
    void 작가_홈_결제_다시_알리기_할_일은_이전과_같은_키를_준다() throws Exception {
        long project = saveProject("PAYMENT", 0);
        jdbc.update("UPDATE projects SET payment_opened_at = ?, payment_deadline = ? WHERE id = ?",
                LocalDateTime.now(), LocalDateTime.now().plusDays(1), project);
        long ticket = ticketWithPayment(project, saveMember(MemberType.FAN), "JP", 1, "PAYMENT_PENDING", "WAITING");
        jdbc.update("UPDATE payments SET payment_deadline = ? WHERE participation_id = ?", LocalDateTime.now().plusHours(10), ticket);

        JsonNode dashboard = data(get("/api/v1/artists/me/dashboard"), owner(project));
        JsonNode todo = dashboard.get("todos").get(0);
        assertThat(keys(todo)).containsExactly("type", "projectId", "title", "version", "pendingCount", "pendingQuantity",
                "paidCount", "totalCount", "paymentDeadline", "remainingSeconds", "canRemind", "nextReminderAvailableAt", "translation");
        assertThat(todo.path("translation").path("status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(todo.get("type").asText()).isEqualTo("PAYMENT_REMINDER");
        assertThat(todo.get("nextReminderAvailableAt").isNull()).isTrue();
    }

    @Test
    void Swagger에_정산과_할_일_타입이_문서화된다() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.ArtistSettlementPage.properties.summary").exists())
                .andExpect(jsonPath("$.components.schemas.ArtistSettlementDetail.properties.card").exists())
                .andExpect(jsonPath("$.components.schemas.ArtistSettlementRow.properties.netAmount").exists())
                .andExpect(jsonPath("$.components.schemas.ArtistTodoPaymentReminder.properties.nextReminderAvailableAt").exists())
                .andExpect(jsonPath("$.components.schemas.ArtistTodoShipment.properties.countryCode").exists())
                .andExpect(jsonPath("$.components.schemas.ArtistTodoProposal.properties.goodsTypes").exists())
                .andExpect(jsonPath("$.paths['/api/v1/artists/me/settlements'].get.responses['200'].content['*/*'].schema['$ref']")
                        .value("#/components/schemas/BaseResponseArtistSettlementPage"));
    }

    @Test
    void Swagger_할_일의_type에_세_종류와_매핑이_노출된다() throws Exception {
        String body = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        var schemas = json.readTree(body).path("components").path("schemas");
        assertThat(schemas.path("ArtistTodo").path("properties").path("type").path("enum"))
                .isEqualTo(json.readTree("[\"PAYMENT_REMINDER\",\"SHIPMENT\",\"PROPOSAL\"]"));
        assertThat(schemas.path("ArtistTodo").path("discriminator").path("mapping").path("PAYMENT_REMINDER").asText())
                .isEqualTo("#/components/schemas/ArtistTodoPaymentReminder");
        assertThat(schemas.path("ArtistTodoPaymentReminder").path("properties").path("type").path("enum"))
                .isEqualTo(json.readTree("[\"PAYMENT_REMINDER\"]"));
        assertThat(schemas.path("ArtistTodoShipment").path("properties").path("type").path("enum"))
                .isEqualTo(json.readTree("[\"SHIPMENT\"]"));
        assertThat(schemas.path("ArtistTodoProposal").path("properties").path("type").path("enum"))
                .isEqualTo(json.readTree("[\"PROPOSAL\"]"));
    }

    @Test
    void Swagger_작가_나룻배_금액과_내림_환불상태를_문서화한다() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.ArtistProjectBoat.properties.goalAmount.type").value("integer"))
                .andExpect(jsonPath("$.components.schemas.ArtistProjectBoat.properties.fundedAmount.type").value("integer"))
                .andExpect(jsonPath("$.components.schemas.ArtistProjectBoat.properties.achievementRate.type").value("integer"))
                .andExpect(jsonPath("$.components.schemas.ProjectDetailResponse.properties.refundStatus.enum")
                        .value(org.hamcrest.Matchers.contains("NO_REFUND", "IN_PROGRESS", "ACTION_REQUIRED", "INTEGRATION_PENDING", "COMPLETED", "POLICY_PENDING")));
    }

    private JsonNode data(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, String token) throws Exception {
        String body = mvc.perform(request.header("Authorization", token)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return json.readTree(body).get("data");
    }

    private static List<String> keys(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
