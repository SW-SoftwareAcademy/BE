package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.participation.service.PaymentRefundProcessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** REFUND-FLOW-20261125: 내림·결제 미달 확정 자동 환불, 3회 재시도, 계좌이체 환불(B19), USDC 연동 대기(B18). PG는 모의 응답. */
@Import(RefundFlowIntegrationTest.Gateway.class)
@TestPropertySource(properties = {
        "app.portone.store-id=store-test", "app.portone.channel-key=channel-key-test",
        "app.portone.api-secret=api-secret-test", "app.portone.webhook-secret=whsec_d2ViaG9vay1maXh0dXJl",
        "app.payout-account.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.participation.scheduling-enabled=false", "app.settlement.repair-enabled=false"
})
class RefundFlowIntegrationTest extends ReportTestSupport {
    @Autowired Fixture gateway;
    @Autowired PaymentRefundProcessor processor;

    @BeforeEach
    void reset() {
        gateway.lookups.clear();
        gateway.cancels.clear();
        gateway.cancelStatus = 200;
    }

    @Test
    void takedownRefundsOnlyUnshippedCountriesAndCompletesAfterPgConfirmsCancellation() throws Exception {
        String admin = admin();
        long project = saveProject("PRODUCTION", 0);
        destination(project, "JP", 1);
        destination(project, "US", 1);
        jdbc.update("update project_countries set shipped_at=? where project_id=? and country_code='JP'", LocalDateTime.now().minusDays(1), project);
        Member shippedFan = saveMember(MemberType.FAN);
        Member waitingFan = saveMember(MemberType.FAN);
        long shipped = cardTicket(project, shippedFan, "JP", 1, "SHIPPED");
        long waiting = cardTicket(project, waitingFan, "US", 2, "PRODUCTION");

        JsonNode result = data(mvc.perform(takedown(admin, project)).andExpect(status().isOk()).andReturn());
        assertThat(result.get("refundBatchStatus").asText()).isEqualTo("IN_PROGRESS");
        assertThat(result.get("refundablePaymentCount").asInt()).isEqualTo(1);
        assertThat(count("select count(*) from payment_refunds where participation_id=?", shipped)).isZero();
        long refund = refundId(waiting);
        assertThat(sqlString("select status from payment_refunds where id=?", refund)).isEqualTo("PENDING");
        assertThat(gateway.cancels).isEmpty();

        String pg = pgId(waiting);
        gateway.lookups.put(pg, cancelled(pg));
        processor.process(refund);

        assertThat(gateway.cancels).containsExactly(pg + "|\"refund-" + refund + "\"");
        assertThat(sqlString("select status from payments where participation_id=?", waiting)).isEqualTo("REFUNDED");
        assertThat(sqlString("select status from payments where participation_id=?", shipped)).isEqualTo("PAID");
        assertThat(sqlString("select status from payment_refunds where id=?", refund)).isEqualTo("COMPLETED");
        assertThat(sqlString("select completion_method from payment_refunds where id=?", refund)).isEqualTo("CARD_CANCEL");
        assertThat(sqlString("select status from moderation_refund_work where project_id=?", project)).isEqualTo("COMPLETED");
        assertThat(count("select count(*) from notifications where member_id=? and notification_type='REFUND_NOTICE'", waitingFan.getId())).isEqualTo(1);
        mvc.perform(get(PROJECTS + "/" + project)).andExpect(jsonPath("$.data.refundStatus").value("COMPLETED"));
        mvc.perform(get("/api/v1/participations/" + waiting + "/payment").header("Authorization", bearer(waitingFan)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.refund.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.refund.completionMethod").value("CARD_CANCEL"))
                .andExpect(jsonPath("$.data.refund.accountInputAvailable").value(false));

        // 이미 끝난 건은 다시 처리해도 PG를 부르지 않는다.
        processor.process(refund);
        assertThat(gateway.cancels).hasSize(1);
    }

    @Test
    void paymentFailureConfirmRefundsPaidTicketsAndHandsOverAfterThreeFailedAttempts() throws Exception {
        String admin = admin();
        long project = saveProject("FAILED", 0);
        jdbc.update("update projects set failure_reason='PAYMENT_INCOMPLETE', failure_decision_pending_at=? where id=?", LocalDateTime.now(), project);
        destination(project, "JP", 1);
        Member fan = saveMember(MemberType.FAN);
        long ticket = cardTicket(project, fan, "JP", 1, "DEPARTURE_PENDING");

        mvc.perform(updateStatus(owner(project), project, "CONFIRM_FAILURE", version(project))).andExpect(status().isOk());
        assertThat(sqlString("select status from participations where id=?", ticket)).isEqualTo("RECRUIT_FAILED");
        long refund = refundId(ticket);
        assertThat(sqlString("select reason from payment_refunds where id=?", refund)).isEqualTo("PAYMENT_INCOMPLETE");

        String pg = pgId(ticket);
        gateway.cancelStatus = 503;
        gateway.lookups.put(pg, approved(pg));
        processor.process(refund);
        assertThat(sqlString("select status from payment_refunds where id=?", refund)).isEqualTo("PENDING");
        assertThat(count("select attempt_count from payment_refunds where id=?", refund)).isEqualTo(1);
        LocalDateTime next = jdbc.queryForObject("select next_attempt_at from payment_refunds where id=?", LocalDateTime.class, refund);
        assertThat(next).isAfter(LocalDateTime.now().plusMinutes(3));
        // 기한 전에는 다시 시도하지 않는다.
        processor.process(refund);
        assertThat(count("select attempt_count from payment_refunds where id=?", refund)).isEqualTo(1);

        for (int attempt = 2; attempt <= 3; attempt++) {
            jdbc.update("update payment_refunds set next_attempt_at=? where id=?", LocalDateTime.now().minusSeconds(1), refund);
            processor.processDue();
        }
        assertThat(sqlString("select status from payment_refunds where id=?", refund)).isEqualTo("ACTION_REQUIRED");
        assertThat(count("select attempt_count from payment_refunds where id=?", refund)).isEqualTo(3);
        assertThat(sqlString("select last_error_code from payment_refunds where id=?", refund)).isEqualTo("PG_CANCEL_REJECTED_503");
        assertThat(sqlString("select status from payments where participation_id=?", ticket)).isEqualTo("PAID");
        assertThat(gateway.cancels).hasSize(3).allMatch(value -> value.endsWith("\"refund-" + refund + "\""));

        long paymentId = paymentId(ticket);
        JsonNode queue = data(mvc.perform(get("/api/v1/admin/work-queue").param("size", "100").header("Authorization", admin)).andReturn());
        assertThat(queue.at("/counts/refundActions").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(queue.get("content").findValues("type").stream().map(JsonNode::asText)).contains("REFUND_ACTION_REQUIRED");
        mvc.perform(get("/api/v1/admin/payments").param("bucket", "ACTION_REQUIRED").param("size", "100").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[?(@.paymentId==" + paymentId + ")].refundStatus").value("ACTION_REQUIRED"));
        mvc.perform(get("/api/v1/admin/payments/" + paymentId).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refund.status").value("ACTION_REQUIRED"))
                .andExpect(jsonPath("$.data.refund.attemptCount").value(3))
                .andExpect(jsonPath("$.data.refund.allowedActions[0]").value("REQUEST_ACCOUNT"))
                .andExpect(jsonPath("$.data.refund.lastError.code").value("PG_CANCEL_REJECTED_503"));
    }

    @Test
    void bankRefundRequestsAccountStoresItEncryptedAndRecordsTransfer() throws Exception {
        String admin = admin();
        long project = saveProject("PAYMENT", 0);
        destination(project, "JP", 1);
        Member fan = saveMember(MemberType.FAN);
        Member other = saveMember(MemberType.FAN);
        long ticket = paidTicket(project, fan, "JP", 1, "DEPARTURE_PENDING");
        mvc.perform(takedown(admin, project)).andExpect(status().isOk());
        long refund = refundId(ticket);
        long paymentId = paymentId(ticket);
        // 카드 주문 정보가 없는 결제는 재시도 없이 바로 관리자 처리로 넘어간다.
        processor.process(refund);
        assertThat(sqlString("select status from payment_refunds where id=?", refund)).isEqualTo("ACTION_REQUIRED");
        assertThat(sqlString("select last_error_code from payment_refunds where id=?", refund)).isEqualTo("CARD_REFUND_UNAVAILABLE");
        assertThat(gateway.cancels).isEmpty();

        long version = refundVersion(refund);
        mvc.perform(accountRequest(admin, paymentId, null, version)).andExpect(status().isBadRequest());
        mvc.perform(accountRequest(admin, paymentId, "request-" + refund, version + 1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND409_01"));
        mvc.perform(accountRequest(bearer(fan), paymentId, "fan-" + refund, version)).andExpect(status().isForbidden());
        JsonNode requested = data(mvc.perform(accountRequest(admin, paymentId, "request-" + refund, version))
                .andExpect(status().isCreated()).andReturn());
        assertThat(requested.get("status").asText()).isEqualTo("ACCOUNT_REQUESTED");
        JsonNode replay = data(mvc.perform(accountRequest(admin, paymentId, "request-" + refund, version))
                .andExpect(status().isCreated()).andReturn());
        assertThat(replay).isEqualTo(requested);
        mvc.perform(accountRequest(admin, paymentId, "request-" + refund, version + 5)).andExpect(status().isConflict());
        assertThat(count("select count(*) from notifications where member_id=? and notification_type='REFUND_NOTICE'", fan.getId())).isEqualTo(1);

        long submitVersion = refundVersion(refund);
        mvc.perform(submit(bearer(other), ticket, "110-1234-56789", submitVersion)).andExpect(status().isNotFound());
        mvc.perform(submit(bearer(fan), ticket, "12-34", submitVersion)).andExpect(status().isBadRequest());
        mvc.perform(submit(bearer(fan), ticket, "110-1234-56789", submitVersion + 1)).andExpect(status().isConflict());
        mvc.perform(submit(bearer(fan), ticket, "110-1234-56789", submitVersion)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCOUNT_SUBMITTED"))
                .andExpect(jsonPath("$.data.account.accountMasked").value("****6789"))
                .andExpect(jsonPath("$.data.accountInputAvailable").value(true));
        String cipher = sqlString("select account_number_ciphertext from payment_refunds where id=?", refund);
        assertThat(cipher).doesNotContain("11012345678").doesNotContain("56789");
        mvc.perform(get("/api/v1/participations/" + ticket + "/payment").header("Authorization", bearer(fan)))
                .andExpect(jsonPath("$.data.refund.status").value("ACCOUNT_SUBMITTED"))
                .andExpect(jsonPath("$.data.refund.account.accountMasked").value("****6789"));
        String detail = mvc.perform(get("/api/v1/admin/payments/" + paymentId).header("Authorization", admin))
                .andExpect(jsonPath("$.data.refund.allowedActions[0]").value("CONFIRM_BANK_REFUND"))
                .andReturn().getResponse().getContentAsString();
        assertThat(detail).doesNotContain("11012345678");

        long bankVersion = refundVersion(refund);
        mvc.perform(bankRefund(admin, paymentId, "bank-" + refund, bankVersion, LocalDateTime.now().plusDays(1))).andExpect(status().isBadRequest());
        mvc.perform(bankRefund(admin, paymentId, "bank-stale-" + refund, bankVersion - 1, null)).andExpect(status().isConflict());
        JsonNode done = data(mvc.perform(bankRefund(admin, paymentId, "bank-" + refund, bankVersion, null))
                .andExpect(status().isOk()).andReturn());
        assertThat(done.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(done.get("completionMethod").asText()).isEqualTo("BANK_TRANSFER");
        assertThat(sqlString("select status from payments where participation_id=?", ticket)).isEqualTo("REFUNDED");
        assertThat(sqlString("select status from moderation_refund_work where project_id=?", project)).isEqualTo("COMPLETED");
        assertThat(count("select count(*) from operation_audit_logs where target_type='PAYMENT' and target_id=? and action_type in ('REFUND_ACCOUNT_REQUESTED','BANK_REFUND_CONFIRMED')",
                paymentId)).isEqualTo(2);
        assertThat(count("select count(*) from notifications where member_id=? and notification_type='REFUND_NOTICE'", fan.getId())).isEqualTo(2);
        mvc.perform(submit(bearer(fan), ticket, "110-1234-00000", refundVersion(refund))).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/admin/payments").param("bucket", "REFUND").param("size", "100").header("Authorization", admin))
                .andExpect(jsonPath("$.data.content[?(@.paymentId==" + paymentId + ")].refundStatus").value("COMPLETED"));
    }

    @Test
    void usdcRefundWaitsForWeb3AndAlreadyRefundedCardIsClosedWithoutCallingPg() throws Exception {
        String admin = admin();
        long project = saveProject("PAYMENT", 0);
        destination(project, "JP", 2);
        Member usdcFan = saveMember(MemberType.FAN);
        Member cardFan = saveMember(MemberType.FAN);
        long usdc = paidTicket(project, usdcFan, "JP", 1, "DEPARTURE_PENDING");
        jdbc.update("update payments set payment_method_type='USDC' where participation_id=?", usdc);
        jdbc.update("update participations set payment_method_type='USDC' where id=?", usdc);
        long card = cardTicket(project, cardFan, "JP", 2, "DEPARTURE_PENDING");

        mvc.perform(takedown(admin, project)).andExpect(status().isOk());
        assertThat(sqlString("select status from payment_refunds where participation_id=?", usdc)).isEqualTo("INTEGRATION_PENDING");
        // 웹훅이 먼저 도착해 이미 환불로 기록된 카드 결제
        jdbc.update("update payments set status='REFUNDED' where participation_id=?", card);
        processor.processDue();
        assertThat(sqlString("select status from payment_refunds where participation_id=?", card)).isEqualTo("COMPLETED");
        assertThat(gateway.cancels).isEmpty();
        assertThat(sqlString("select status from payment_refunds where participation_id=?", usdc)).isEqualTo("INTEGRATION_PENDING");
        assertThat(sqlString("select status from moderation_refund_work where project_id=?", project)).isEqualTo("INTEGRATION_PENDING");
        mvc.perform(get("/api/v1/admin/payments/" + paymentId(usdc)).header("Authorization", admin))
                .andExpect(jsonPath("$.data.refund.status").value("INTEGRATION_PENDING"))
                .andExpect(jsonPath("$.data.refundQuote.unavailableReason").value("INTEGRATION_PENDING"));
    }

    @Test
    void legacyPolicyPendingTakedownIsNotRefundedUnlessExplicitlyEnabled() throws Exception {
        long project = saveProject("TAKEN_DOWN", 0);
        destination(project, "JP", 1);
        long ticket = cardTicket(project, saveMember(MemberType.FAN), "JP", 1, "DEPARTURE_PENDING");
        Long actor = members.findAll().getFirst().getId();
        jdbc.update("insert into moderation_refund_work(project_id, actor_id, reason, status, created_at) values (?, ?, '옛 내림', 'POLICY_PENDING', ?)",
                project, actor, LocalDateTime.now().minusDays(3));

        processor.processDue();
        assertThat(count("select count(*) from payment_refunds where participation_id=?", ticket)).isZero();
        assertThat(sqlString("select status from moderation_refund_work where project_id=?", project)).isEqualTo("POLICY_PENDING");

        ReflectionTestUtils.setField(processor, "processLegacyPolicyPending", true);
        try {
            String pg = pgId(ticket);
            gateway.lookups.put(pg, cancelled(pg));
            processor.processDue();
        } finally {
            ReflectionTestUtils.setField(processor, "processLegacyPolicyPending", false);
        }
        assertThat(sqlString("select status from payment_refunds where participation_id=?", ticket)).isEqualTo("COMPLETED");
        assertThat(sqlString("select status from moderation_refund_work where project_id=?", project)).isEqualTo("COMPLETED");
    }

    private long cardTicket(long project, Member fan, String country, int number, String status) {
        long ticket = paidTicket(project, fan, country, number, status);
        String pg = "jogakbocard" + UUID.randomUUID().toString().replace("-", "");
        jdbc.update("""
                update payments set pg_payment_id=?, charge_currency='USD', charge_amount_minor=860, checkout_store_id='store-test',
                    checkout_channel_key='channel-key-test', checkout_order_name='테스트 키링' where participation_id=?
                """, pg, ticket);
        return ticket;
    }

    private MockHttpServletRequestBuilder takedown(String admin, long project) throws Exception {
        return post("/api/v1/admin/projects/" + project + "/takedown").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("reason", "작가와 연락이 닿지 않아요.", "expectedVersion", version(project))));
    }

    private MockHttpServletRequestBuilder accountRequest(String token, long payment, String key, long version) throws Exception {
        var request = post("/api/v1/admin/payments/" + payment + "/refund-account-requests").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("expectedVersion", version)));
        return key == null ? request : request.header("Idempotency-Key", key);
    }

    private MockHttpServletRequestBuilder submit(String token, long ticket, String number, long version) throws Exception {
        return put("/api/v1/participations/" + ticket + "/refund-account").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("bankName", "국민은행", "accountNumber", number, "holderName", "사쿠라",
                        "expectedVersion", version)));
    }

    private MockHttpServletRequestBuilder bankRefund(String token, long payment, String key, long version, LocalDateTime at) throws Exception {
        var body = new LinkedHashMap<String, Object>();
        body.put("bankTransferConfirmed", true);
        body.put("transferredAt", at);
        body.put("memo", "국민은행 이체");
        body.put("expectedVersion", version);
        return post("/api/v1/admin/payments/" + payment + "/bank-refund-confirmation").header("Authorization", token)
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    private long refundId(long ticket) {
        return jdbc.queryForObject("select id from payment_refunds where participation_id=?", Long.class, ticket);
    }

    private long refundVersion(long refund) {
        return jdbc.queryForObject("select version from payment_refunds where id=?", Long.class, refund);
    }

    private long paymentId(long ticket) {
        return jdbc.queryForObject("select id from payments where participation_id=?", Long.class, ticket);
    }

    private String pgId(long ticket) {
        return sqlString("select pg_payment_id from payments where participation_id=?", ticket);
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private static String approved(String id) {
        return """
                {"id":"%s","storeId":"store-test","status":"PAID","paidAt":"%s","amount":{"total":860,"paid":860},
                "currency":"USD","channel":{"key":"channel-key-test"},"method":{"type":"PaymentMethodCard"}}
                """.formatted(id, Instant.now().minusSeconds(3600));
    }

    private static String cancelled(String id) {
        return """
                {"id":"%s","storeId":"store-test","status":"CANCELLED","cancelledAt":"%s",
                "amount":{"total":860,"cancelled":860},"currency":"USD","channel":{"key":"channel-key-test"}}
                """.formatted(id, Instant.now());
    }

    @TestConfiguration
    static class Gateway {
        @Bean Fixture refundGatewayFixture() {
            return new Fixture();
        }

        @Bean RestClientCustomizer refundGateway(Fixture fixture) {
            return builder -> builder.requestInterceptor((request, body, execution) -> {
                assertThat(request.getURI().getHost()).isEqualTo("api.portone.io");
                String[] parts = request.getURI().getPath().split("/");
                String id = parts[2];
                if (request.getMethod() == HttpMethod.POST && request.getURI().getPath().endsWith("/cancel")) {
                    fixture.cancels.add(id + "|" + request.getHeaders().getFirst("Idempotency-Key"));
                    assertThat(new String(body, StandardCharsets.UTF_8)).contains("\"currentCancellableAmount\":860", "store-test");
                    return fixture.cancelStatus == 200 ? reply("{}") : new MockClientHttpResponse(new byte[0], HttpStatus.valueOf(fixture.cancelStatus));
                }
                String found = fixture.lookups.get(id);
                return found == null ? new MockClientHttpResponse(new byte[0], HttpStatus.NOT_FOUND) : reply(found);
            });
        }

        private static MockClientHttpResponse reply(String body) {
            var response = new MockClientHttpResponse(body.getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            return response;
        }
    }

    static class Fixture {
        final Map<String, String> lookups = new ConcurrentHashMap<>();
        final List<String> cancels = Collections.synchronizedList(new ArrayList<>());
        volatile int cancelStatus = 200;
    }
}
