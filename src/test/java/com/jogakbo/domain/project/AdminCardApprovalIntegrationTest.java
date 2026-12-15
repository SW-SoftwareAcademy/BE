package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admin card approval re-check / cancellation: authorization, state guards, audit trail, idempotency. */
@Import(CardCheckoutIntegrationTest.GatewayConfig.class)
@TestPropertySource(properties = {
        "app.portone.store-id=store-test", "app.portone.channel-key=channel-key-test",
        "app.portone.api-secret=api-secret-test", "app.portone.webhook-secret=whsec_d2ViaG9vay1maXh0dXJl",
        "server.address=127.0.0.1", "app.portone.sandbox-channel-key=channel-key-test",
        "app.exchange.krw-per-usd=1336.58", "app.exchange.php-per-usd=58.5"
})
class AdminCardApprovalIntegrationTest extends ReportTestSupport {
    private static final String START = "/api/v1/participations/{id}/payment";
    private static final String COMPLETE = "/api/v1/payments/{id}/complete";
    private static final String RECHECK = "/api/v1/admin/payments/{id}/approval-confirmation";
    private static final String CANCEL = "/api/v1/admin/payments/{id}/approval-cancellation";
    private static final String REASON = "{\"reason\":\"PG 승인이 주문과 맞지 않아 취소\"}";

    @Autowired CardCheckoutIntegrationTest.GatewayFixture gateway;
    @Value("${spring.jpa.properties.hibernate.jdbc.time_zone}") String jdbcTimeZone;

    @BeforeEach
    void resetGateway() {
        gateway.reply(null);
        gateway.registered = null;
        gateway.cancelled = null;
        gateway.failRegistration = false;
        gateway.nextLookup.set(null);
    }

    @Test
    void onlyAdministratorsMayRecheckOrCancelAndCancelRequiresAReason() throws Exception {
        var ticket = held(Instant.now().plusSeconds(20));
        String fan = ticket.token();
        for (String path : new String[] {RECHECK, CANCEL}) {
            mvc.perform(post(path, ticket.paymentId()).contentType(MediaType.APPLICATION_JSON).content(REASON))
                    .andExpect(status().is(org.hamcrest.Matchers.anyOf(
                            org.hamcrest.Matchers.is(401), org.hamcrest.Matchers.is(403))));
            mvc.perform(post(path, ticket.paymentId()).header("Authorization", fan)
                    .contentType(MediaType.APPLICATION_JSON).content(REASON)).andExpect(status().isForbidden());
        }
        String admin = admin();
        mvc.perform(post(CANCEL, ticket.paymentId()).header("Authorization", admin)).andExpect(status().isBadRequest());
        for (String body : new String[] {"{}", "{\"reason\":\"   \"}", "{\"reason\":\"" + "가".repeat(301) + "\"}"}) {
            mvc.perform(post(CANCEL, ticket.paymentId()).header("Authorization", admin)
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        assertThat(gateway.cancelled).isNull();
        assertThat(lastFailure(ticket)).isEqualTo("CARD_APPROVAL_REVIEW");
        assertThat(auditCount("CARD_APPROVAL_CANCELLATION_REQUESTED", ticket)).isZero();
    }

    @Test
    void refusesToCancelAnApprovalThatARecheckWouldConfirmAndRecheckConfirmsIt() throws Exception {
        var ticket = held(Instant.now().plusSeconds(20));
        String admin = admin();
        // The provider clock caught up: the approval is now valid for this order.
        gateway.reply(approved(ticket.pgId(), 860, "channel-key-test", Instant.now().minusSeconds(1)));
        mvc.perform(post(CANCEL, ticket.paymentId()).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(REASON))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT409_07"));
        assertThat(gateway.cancelled).isNull();
        assertThat(lastFailure(ticket)).isEqualTo("CARD_APPROVAL_REVIEW");
        assertThat(auditCount("CARD_APPROVAL_CANCELLATION_REQUESTED", ticket)).isZero();

        mvc.perform(post(RECHECK, ticket.paymentId()).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("PAID"));
        assertThat(paymentStatus(ticket)).isEqualTo("PAID");
        assertThat(gateway.cancelled).isNull();
        assertThat(auditCount("CARD_APPROVAL_RECHECKED", ticket)).isEqualTo(1);

        // A confirmed payment can never be cancelled through this endpoint.
        mvc.perform(post(CANCEL, ticket.paymentId()).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(REASON))
                .andExpect(status().isConflict());
        assertThat(gateway.cancelled).isNull();
        assertThat(paymentStatus(ticket)).isEqualTo("PAID");
    }

    @Test
    void cancelsAnUnconfirmableApprovalOnceWritesAuditAndIsIdempotent() throws Exception {
        var ticket = held(Instant.now().plusSeconds(3600));
        String admin = admin();
        // First lookup (admin precheck) sees the paid approval; the lookup after the cancel sees it cancelled.
        gateway.reply(approved(ticket.pgId(), 860, "channel-key-test", Instant.now().plusSeconds(3600)));
        gateway.nextLookup.set(() -> gateway.reply(cancelled(ticket.pgId(), "channel-key-test")));
        mvc.perform(post(CANCEL, ticket.paymentId()).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(REASON))
                .andExpect(status().isOk());
        assertThat(gateway.cancelled).isEqualTo(ticket.pgId());
        assertThat(lastFailure(ticket)).isEqualTo("CARD_APPROVAL_CANCELLED");
        assertThat(paymentStatus(ticket)).isNotEqualTo("PAID");
        assertThat(auditCount("CARD_APPROVAL_CANCELLATION_REQUESTED", ticket)).isEqualTo(1);
        assertThat(auditCount("CARD_APPROVAL_CANCELLATION_CHECKED", ticket)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT reason FROM operation_audit_logs WHERE action_type=? AND target_id=?",
                String.class, "CARD_APPROVAL_CANCELLATION_REQUESTED", ticket.paymentId())).contains("PG 승인");

        // Repeating the request does not call the provider again.
        gateway.cancelled = null;
        gateway.reply(cancelled(ticket.pgId(), "channel-key-test"));
        mvc.perform(post(CANCEL, ticket.paymentId()).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(REASON))
                .andExpect(status().isOk());
        assertThat(gateway.cancelled).isNull();
        assertThat(lastFailure(ticket)).isEqualTo("CARD_APPROVAL_CANCELLED");
        assertThat(auditCount("CARD_APPROVAL_CANCELLATION_REQUESTED", ticket)).isEqualTo(1);
    }

    @Test
    void leavesStateAndProviderUntouchedWhenTheProviderCannotBeVerified() throws Exception {
        var ticket = held(Instant.now().plusSeconds(20));
        String admin = admin();
        gateway.failLookup();
        mvc.perform(post(CANCEL, ticket.paymentId()).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(REASON))
                .andExpect(status().isServiceUnavailable());
        assertThat(gateway.cancelled).isNull();
        assertThat(lastFailure(ticket)).isEqualTo("CARD_APPROVAL_REVIEW");
        assertThat(auditCount("CARD_APPROVAL_CANCELLATION_REQUESTED", ticket)).isZero();
        mvc.perform(post(CANCEL, 999_999_999L).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(REASON)).andExpect(status().isNotFound());
    }

    // ---- fixtures ----

    /** A payable card ticket whose approval was reported with the given paidAt and is held for review. */
    private Held held(Instant paidAt) throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        long paymentId = checkout.path("paymentId").asLong();
        String pgId = checkout.path("pgPayment").path("paymentId").asText();
        gateway.reply(approved(pgId, 860, "channel-key-test", paidAt));
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REVIEW_REQUIRED"));
        gateway.cancelled = null;
        return new Held(ticket.id(), paymentId, pgId, ticket.token());
    }

    private String lastFailure(Held held) {
        return jdbc.queryForObject("SELECT last_failure_code FROM payments WHERE id=?", String.class, held.paymentId());
    }

    private String paymentStatus(Held held) {
        return jdbc.queryForObject("SELECT status FROM payments WHERE id=?", String.class, held.paymentId());
    }

    private long auditCount(String action, Held held) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM operation_audit_logs WHERE action_type=? AND target_id=?",
                Long.class, action, held.paymentId());
    }

    private Ticket payableTicket() {
        long project = saveProject("PAYMENT", 0);
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("""
                UPDATE projects SET payment_opened_at = ?, payment_deadline = ?, goal_quantity = 1, current_quantity = 1
                WHERE id = ?
                """, jdbcTime(now.minus(1, ChronoUnit.HOURS)), jdbcTime(now.plus(2, ChronoUnit.HOURS)), project);
        destination(project, "JP", 1);
        var fan = saveMember(MemberType.FAN);
        long id = ticketWithPayment(project, fan, "JP", 1, "PAYMENT_PENDING", "WAITING");
        jdbc.update("UPDATE payments SET payment_deadline = ?, created_at = ? WHERE participation_id = ?",
                jdbcTime(now.plus(1, ChronoUnit.HOURS)), jdbcTime(now.minus(5, ChronoUnit.MINUTES)), id);
        return new Ticket(id, bearer(fan));
    }

    private LocalDateTime jdbcTime(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneId.of(jdbcTimeZone));
    }

    private JsonNode start(Ticket ticket) throws Exception {
        var result = mvc.perform(post(START, ticket.id()).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pgPayment.totalAmount").value(860));
        return json.readTree(result.andReturn().getResponse().getContentAsString()).path("data");
    }

    private static String approved(String id, int amount, String channel, Instant paidAt) {
        return """
                {"id":"%s","storeId":"store-test","status":"PAID","paidAt":"%s","amount":{"total":%d,"paid":%d},
                "currency":"USD","channel":{"key":"%s"},"method":{"type":"PaymentMethodCard"}}
                """.formatted(id, paidAt, amount, amount, channel);
    }

    private static String cancelled(String id, String channel) {
        return """
                {"id":"%s","storeId":"store-test","status":"CANCELLED","cancelledAt":"%s",
                "amount":{"total":860,"cancelled":860},"currency":"USD","channel":{"key":"%s"}}
                """.formatted(id, Instant.now(), channel);
    }

    private record Ticket(long id, String token) {}

    private record Held(long ticketId, long paymentId, String pgId, String token) {}
}
