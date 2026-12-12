package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.participation.service.FundingLifecycleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(CardCheckoutIntegrationTest.GatewayConfig.class)
@TestPropertySource(properties = {
        "app.portone.store-id=store-test", "app.portone.channel-key=channel-key-test",
        "app.portone.api-secret=api-secret-test", "app.portone.webhook-secret=whsec_d2ViaG9vay1maXh0dXJl",
        "server.address=127.0.0.1", "app.portone.sandbox-channel-key=channel-key-test",
        "app.exchange.krw-per-usd=1336.58", "app.exchange.php-per-usd=58.5"
})
class CardCheckoutIntegrationTest extends ProjectLifecycleTestSupport {
    private static final String START = "/api/v1/participations/{id}/payment";
    private static final String COMPLETE = "/api/v1/payments/{id}/complete";
    private static final String RECEIPT = "/api/v1/payments/{id}/receipt";
    private static final String WEBHOOK = "/api/v1/payments/webhook/portone";

    @Autowired GatewayFixture gateway;
    @Autowired FundingLifecycleService lifecycle;
    @Autowired com.jogakbo.domain.participation.service.CardCheckoutService checkoutService;
    @Autowired com.jogakbo.domain.participation.repository.ParticipationPaymentRepository paymentRepository;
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
    void exposesLocalSandboxRegistrationInSwaggerAndRegistersWithoutWritingPayments() throws Exception {
        String path = "/payments/{paymentId}/pre-register";
        var docs = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(json.readTree(docs.getContentAsString()).path("paths").path(path).path("post").path("security").isEmpty())
                .isTrue();
        var paymentCount = jdbc.queryForObject("SELECT COUNT(*) FROM payments", Long.class);

        mvc.perform(post(path, "new")).andExpect(status().isForbidden());
        mvc.perform(post(path, "real-order").header("Origin", "http://localhost:80"))
                .andExpect(status().isBadRequest());
        assertThat(gateway.registered).isNull();

        var response = mvc.perform(post(path, "new").header("Origin", "http://localhost:80"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAmount").value(100))
                .andExpect(jsonPath("$.data.currency").value("USD"))
                .andReturn().getResponse();
        String orderId = json.readTree(response.getContentAsString()).at("/data/paymentId").asText();
        assertThat(orderId).matches("jogakbo-demo-[a-f0-9]{32}");
        assertThat(gateway.registered.idempotencyKey()).isEqualTo("\"" + orderId + "\"");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments", Long.class)).isEqualTo(paymentCount);
    }

    @Test
    void documentsWhereToGetBothPaymentIdsAndHowPortOneAuthenticatesTheWebhook() throws Exception {
        var response = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse();
        JsonNode document = json.readTree(response.getContentAsString());
        JsonNode paths = document.path("paths");
        JsonNode start = paths.path("/api/v1/participations/{participationId}/payment").path("post");
        JsonNode complete = paths.path("/api/v1/payments/{paymentId}/complete").path("post");
        JsonNode receipt = paths.path("/api/v1/payments/{paymentId}/receipt").path("get");
        JsonNode webhook = paths.path(WEBHOOK).path("post");

        assertThat(start.path("description").asText()).contains(
                "participationId", "data.paymentId", "data.pgPayment.paymentId",
                "POST https://api.portone.io/payments/{paymentId}/pre-register",
                "https://developers.portone.io/api/rest-v2/payment?v=v2");
        assertThat(complete.path("description").asText()).contains("data.paymentId", "WAITING", "REVIEW_REQUIRED");
        assertThat(start.has("requestBody")).isFalse();
        assertThat(complete.has("requestBody")).isFalse();
        assertThat(start.at("/parameters/0/example").asLong()).isEqualTo(27);
        assertThat(complete.at("/parameters/0/example").asLong()).isEqualTo(501);
        assertThat(receipt.at("/parameters/0/example").asLong()).isEqualTo(501);
        assertThat(receipt.path("description").asText()).contains("PAID", "REFUNDED");
        assertThat(document.at("/components/schemas/PaymentReceipt/properties/amounts/$ref").asText())
                .isEqualTo("#/components/schemas/PaymentReceiptAmounts");
        assertThat(document.at("/components/schemas/PaymentReceipt/properties/method/$ref").asText())
                .isEqualTo("#/components/schemas/PaymentReceiptMethod");
        JsonNode example = start.at("/responses/200/content/application~1json/examples/결제창 요청 값/value/data");
        assertThat(example.path("paymentId").asLong()).isEqualTo(501);
        assertThat(example.at("/pgPayment/paymentId").asText()).startsWith("jogakbocard");
        assertThat(example.at("/pgPayment/locale").asText()).isEqualTo("JA_JP");
        assertThat(start.path("description").asText()).contains("locale", "KO_KR", "JA_JP", "EN_US");
        assertThat(complete.at("/responses/200/content/application~1json/examples/PAID/value/data/paymentStatus").asText())
                .isEqualTo("PAID");

        assertThat(webhook.path("security")).isEmpty();
        assertThat(webhook.has("security")).isTrue();
        assertThat(webhook.path("parameters")).allSatisfy(parameter -> {
            assertThat(parameter.path("in").asText()).isEqualTo("header");
            assertThat(parameter.path("required").asBoolean()).isTrue();
        }).extracting(parameter -> parameter.path("name").asText())
                .containsExactlyInAnyOrder("webhook-id", "webhook-timestamp", "webhook-signature");
        assertThat(webhook.at("/requestBody/content/application~1json/schema/$ref").asText())
                .isEqualTo("#/components/schemas/PortOneWebhookEvent");
        assertThat(document.at("/components/schemas/PortOneWebhookData/properties/paymentId/description").asText())
                .contains("data.pgPayment.paymentId");
        assertThat(webhook.at("/requestBody/content/application~1json/examples/Transaction.Paid/value/type").asText())
                .isEqualTo("Transaction.Paid");
    }

    @Test
    void registersServerAmountReusesOrderAndVerifiesCompletionAndWebhook() throws Exception {
        var ticket = payableTicket();
        mvc.perform(post(START, ticket.id())).andExpect(status().isUnauthorized());
        mvc.perform(post(START, ticket.id()).header("Authorization", otherFan())).andExpect(status().isNotFound());
        var first = start(ticket);
        jdbc.update("UPDATE payments SET total_amount = 12000 WHERE participation_id = ?", ticket.id());
        var second = start(ticket);
        assertThat(second.path("pgPayment")).isEqualTo(first.path("pgPayment"));
        assertThat(gateway.registered.idempotencyKey()).isEqualTo("\"" + gatewayId(first) + "\"");
        assertThat(json.readTree(gateway.registered.body()).path("totalAmount").asInt()).isEqualTo(860);
        assertThat(json.readTree(gateway.registered.body()).path("currency").asText()).isEqualTo("USD");
        mvc.perform(get(START, ticket.id()).header("Authorization", ticket.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amounts.totalAmount").value(12000))
                .andExpect(jsonPath("$.data.charge.currency").value("USD"))
                .andExpect(jsonPath("$.data.charge.amountMinor").value(860));
        assertThat(first.path("pgPayment").toString()).doesNotContain("api-secret-test", "whsec_");

        long paymentId = first.path("paymentId").asLong();
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", otherFan())).andExpect(status().isNotFound());
        gateway.reply(approved(gatewayId(first), 860, "channel-key-test"));
        mvc.perform(webhook(gatewayId(first), Instant.now(), false)).andExpect(status().isUnauthorized());
        assertThat(paymentStatus(ticket.id())).isEqualTo("WAITING");
        mvc.perform(webhook(gatewayId(first), Instant.now().minusSeconds(601), true)).andExpect(status().isUnauthorized());
        mvc.perform(webhook(gatewayId(first), Instant.now(), true)).andExpect(status().isOk());
        mvc.perform(webhook(gatewayId(first), Instant.now(), true)).andExpect(status().isOk());
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("PAID"));
        assertThat(paymentStatus(ticket.id())).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("SELECT status FROM participations WHERE id = ?", String.class, ticket.id()))
                .isEqualTo("DEPARTURE_PENDING");
        mvc.perform(post(START, ticket.id()).header("Authorization", ticket.token())).andExpect(status().isConflict());
    }

    @Test
    void keepsExistingKrwOrderInWonWithUsdPricingConfigured() throws Exception {
        var ticket = payableTicket();
        var pgId = "jogakbocard" + java.util.UUID.randomUUID().toString().replace("-", "");
        jdbc.update("UPDATE payments SET pg_payment_id = ? WHERE participation_id = ?", pgId, ticket.id());
        var response = mvc.perform(post(START, ticket.id()).header("Authorization", ticket.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pgPayment.paymentId").value(pgId))
                .andExpect(jsonPath("$.data.pgPayment.currency").value("KRW"))
                .andExpect(jsonPath("$.data.pgPayment.totalAmount").value(11500))
                .andReturn().getResponse().getContentAsString();
        long paymentId = json.readTree(response).at("/data/paymentId").asLong();
        var paid = (ObjectNode) json.readTree(approved(pgId, 11500, "channel-key-test"));
        paid.put("currency", "KRW");
        gateway.reply(paid.toString());
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("PAID"));
        mvc.perform(get(RECEIPT, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.charge.currency").value("KRW"))
                .andExpect(jsonPath("$.data.charge.amountMinor").value(11500));
    }

    @Test
    void keepsApprovalWithIncorrectChannelOrAmountOutOfPaidTotals() throws Exception {
        for (int amount : new int[] { 859, 860 }) {
            var ticket = payableTicket();
            var checkout = start(ticket);
            String channel = amount == 860 ? "channel-key-different" : "channel-key-test";
            gateway.reply(approved(gatewayId(checkout), amount, channel));
            mvc.perform(post(COMPLETE, checkout.path("paymentId").asLong()).header("Authorization", ticket.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REVIEW_REQUIRED"));
            assertThat(paymentStatus(ticket.id())).isEqualTo("WAITING");
            assertThat(jdbc.queryForObject("SELECT last_failure_code FROM payments WHERE participation_id = ?",
                    String.class, ticket.id())).isEqualTo(amount == 860 ? "CARD_APPROVAL_REVIEW" : "CARD_CANCELLATION_PENDING");
            assertThat(gateway.cancelled).isEqualTo(amount == 860 ? null : gatewayId(checkout));
            gateway.cancelled = null;
            mvc.perform(post(START, ticket.id()).header("Authorization", ticket.token())).andExpect(status().isConflict());
        }
    }

    @Test
    void recoversVerifiedApprovalAfterClockCatchesUpWithoutAnotherCheckoutOrCancellation() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        long id = checkout.path("paymentId").asLong();
        gateway.reply(approved(gatewayId(checkout), 860, "channel-key-test", Instant.now().plusSeconds(20)));
        mvc.perform(post(COMPLETE, id).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REVIEW_REQUIRED"));
        assertThat(paymentRepository.findApprovalRecoveryCandidates(0,org.springframework.data.domain.PageRequest.of(0,50))).contains(id);
        assertThat(checkoutService.recoverApprovedPayment(id)).isFalse();
        gateway.reply(approved(gatewayId(checkout), 860, "channel-key-test"));
        try (var executor = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            Callable<Boolean> recover = () -> {
                if (!gate.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Recovery gate timed out");
                return checkoutService.recoverApprovedPayment(id);
            };
            var first = executor.submit(recover);
            var second = executor.submit(recover);
            gate.countDown();
            assertThat(java.util.List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(checkoutService.recoverApprovedPayment(id)).isFalse();
        assertThat(paymentStatus(ticket.id())).isEqualTo("PAID");
        assertThat(gateway.cancelled).isNull();
        assertThat(jdbc.queryForObject("SELECT paid_at FROM payments WHERE id=?",LocalDateTime.class,id)).isNotNull();
    }

    @Test
    void recoveryNeverCancelsOrAcceptsMismatchedLateOrReleasedApprovals() throws Exception {
        var ticket=payableTicket();
        var checkout=start(ticket);
        long id=checkout.path("paymentId").asLong();
        jdbc.update("UPDATE payments SET last_failure_code='CARD_APPROVAL_REVIEW' WHERE id=?",id);
        for (String reply : new String[] {approved(gatewayId(checkout),859,"channel-key-test"),
                approved(gatewayId(checkout),860,"wrong-channel"),
                approved(gatewayId(checkout),860,"channel-key-test",Instant.now().plusSeconds(20)),
                cancelled(gatewayId(checkout),"channel-key-test")}) {
            gateway.reply(reply);
            assertThat(checkoutService.recoverApprovedPayment(id)).isFalse();
            assertThat(paymentStatus(ticket.id())).isEqualTo("WAITING");
            assertThat(gateway.cancelled).isNull();
        }
        gateway.reply(approved(gatewayId(checkout),860,"channel-key-test"));
        jdbc.update("UPDATE participations SET status='EXPIRED' WHERE id=?",ticket.id());
        assertThat(checkoutService.recoverApprovedPayment(id)).isFalse();
        assertThat(gateway.cancelled).isNull();
        jdbc.update("UPDATE participations SET status='PAYMENT_PENDING' WHERE id=?",ticket.id());
        jdbc.update("UPDATE payments SET payment_deadline=? WHERE id=?",jdbcTime(Instant.now().minusSeconds(60)),id);
        assertThat(checkoutService.recoverApprovedPayment(id)).isFalse();
        assertThat(gateway.cancelled).isNull();
    }

    @Test
    void recoveringOneApprovalKeepsOtherReviewedSeatsAcrossPersonalAndOverallExpiry() throws Exception {
        var first = payableTicket();
        var secondFan = saveMember(MemberType.FAN);
        long secondId = ticketWithPayment(first.projectId(), secondFan, "JP", 2, "PAYMENT_PENDING", "WAITING");
        jdbc.update("UPDATE payments SET payment_deadline=?,created_at=? WHERE participation_id=?",
                jdbcTime(Instant.now().plusSeconds(60)), jdbcTime(Instant.now().minusSeconds(300)), secondId);
        jdbc.update("UPDATE projects SET current_quantity=2,goal_quantity=2 WHERE id=?", first.projectId());
        jdbc.update("UPDATE project_countries SET quantity=2,participant_count=2 WHERE project_id=?", first.projectId());
        var second = new Ticket(secondId, first.projectId(), bearer(secondFan));
        var firstCheckout = start(first);
        var secondCheckout = start(second);
        Instant approval = Instant.now().minusSeconds(2);
        jdbc.update("UPDATE payments SET last_failure_code='CARD_APPROVAL_REVIEW',payment_deadline=? WHERE participation_id IN (?,?)",
                jdbcTime(approval.plusSeconds(1)), first.id(), secondId);
        gateway.reply(approved(gatewayId(firstCheckout), 860, "channel-key-test", approval));
        assertThat(checkoutService.recoverApprovedPayment(firstCheckout.path("paymentId").asLong())).isTrue();
        assertThat(paymentStatus(secondId)).isEqualTo("WAITING");
        assertThat(jdbc.queryForObject("SELECT status FROM participations WHERE id=?", String.class, secondId))
                .isEqualTo("PAYMENT_PENDING");
        for (int goal : new int[]{1, 9999999}) {
            jdbc.update("UPDATE projects SET goal_amount=? WHERE id=?", goal, first.projectId());
            lifecycle.advance(first.projectId(), LocalDateTime.now().plusDays(1));
            assertThat(jdbc.queryForObject("SELECT status FROM projects WHERE id=?", String.class, first.projectId()))
                    .isEqualTo("PAYMENT");
            assertThat(jdbc.queryForObject("SELECT failure_decision_pending_at FROM projects WHERE id=?", LocalDateTime.class, first.projectId()))
                    .isNull();
        }
        assertThat(jdbc.queryForObject("SELECT current_quantity FROM projects WHERE id=?", Integer.class, first.projectId())).isEqualTo(2);
        gateway.reply(approved(gatewayId(secondCheckout), 860, "channel-key-test", approval));
        assertThat(checkoutService.recoverApprovedPayment(secondCheckout.path("paymentId").asLong())).isTrue();
        assertThat(paymentStatus(secondId)).isEqualTo("PAID");
        assertThat(gateway.cancelled).isNull();
    }

    @Test
    void allAdvanceEntrypointsPreserveApprovalReviewAndCancellationPendingSeats() throws Exception {
        for (String entry : new String[]{"funding", "boarding", "ticket"}) {
            for (String failure : new String[]{"CARD_APPROVAL_REVIEW", "CARD_CANCELLATION_PENDING"}) {
                var held = payableTicket();
                jdbc.update("UPDATE payments SET last_failure_code=?,payment_deadline=? WHERE participation_id=?",
                        failure, jdbcTime(Instant.now().minusSeconds(60)), held.id());
                if (entry.equals("funding")) {
                    lifecycle.advance(held.projectId());
                } else if (entry.equals("boarding")) {
                    mvc.perform(post("/api/v1/projects/{id}/participations", held.projectId())
                            .header("Authorization", bearer(saveMember(MemberType.FAN)))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1,\"paymentMethodType\":\"CARD\"}"))
                            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("WAITING"));
                } else {
                    var otherFan = saveMember(MemberType.FAN);
                    long other = ticketWithPayment(held.projectId(), otherFan, "JP", 2, "PAYMENT_PENDING", "WAITING");
                    jdbc.update("UPDATE projects SET current_quantity=2 WHERE id=?", held.projectId());
                    jdbc.update("UPDATE project_countries SET quantity=2,participant_count=2 WHERE project_id=?", held.projectId());
                    mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/participations/{id}", other)
                            .header("Authorization", bearer(otherFan))).andExpect(status().isOk());
                }
                assertThat(paymentStatus(held.id())).isEqualTo("WAITING");
                assertThat(jdbc.queryForObject("SELECT status FROM participations WHERE id=?", String.class, held.id()))
                        .isEqualTo("PAYMENT_PENDING");
                assertThat(jdbc.queryForObject("SELECT current_quantity FROM projects WHERE id=?", Integer.class, held.projectId())).isEqualTo(1);
                assertThat(jdbc.queryForObject("SELECT quantity FROM project_countries WHERE project_id=?", Integer.class, held.projectId())).isEqualTo(1);
                mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/participations/{id}", held.id())
                        .header("Authorization", held.token())).andExpect(status().isConflict());
            }
        }
    }

    @Test
    void artistCannotCloseOrFailUnresolvedApprovalSeats() throws Exception {
        for (String action : new String[]{"COMPLETE_PAYMENT", "CONFIRM_FAILURE"}) {
            var held = payableTicket();
            jdbc.update("UPDATE payments SET last_failure_code='CARD_APPROVAL_REVIEW',payment_deadline=? WHERE participation_id=?",
                    jdbcTime(Instant.now().minusSeconds(60)), held.id());
            jdbc.update("UPDATE projects SET payment_deadline=? WHERE id=?", jdbcTime(Instant.now().minusSeconds(60)), held.projectId());
            if (action.equals("CONFIRM_FAILURE")) {
                jdbc.update("UPDATE projects SET status='FAILED',failure_reason='PAYMENT_INCOMPLETE',failure_decision_pending_at=? WHERE id=?",
                        jdbcTime(Instant.now().minusSeconds(30)), held.projectId());
            }
            mvc.perform(updateStatus(owner(held.projectId()), held.projectId(), action, version(held.projectId())))
                    .andExpect(status().isConflict());
            assertThat(paymentStatus(held.id())).isEqualTo("WAITING");
            assertThat(jdbc.queryForObject("SELECT status FROM participations WHERE id=?", String.class, held.id()))
                    .isEqualTo("PAYMENT_PENDING");
            assertThat(jdbc.queryForObject("SELECT current_quantity FROM projects WHERE id=?", Integer.class, held.projectId())).isEqualTo(1);
        }
    }

    @Test
    void recordsApprovalAfterDeadlineForReviewAndBlocksNewCheckout() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        jdbc.update("UPDATE payments SET payment_deadline = ? WHERE participation_id = ?",
                jdbcTime(Instant.now().minus(1, ChronoUnit.MINUTES)), ticket.id());
        mvc.perform(post(START, ticket.id()).header("Authorization", ticket.token())).andExpect(status().isConflict());
        gateway.reply(approved(gatewayId(checkout), 860, "channel-key-test"));
        mvc.perform(post(COMPLETE, checkout.path("paymentId").asLong()).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REVIEW_REQUIRED"));
        assertThat(paymentStatus(ticket.id())).isEqualTo("WAITING");
        assertThat(gateway.cancelled).isEqualTo(gatewayId(checkout));
        gateway.reply(cancelled(gatewayId(checkout), "channel-key-different"));
        mvc.perform(post(COMPLETE, checkout.path("paymentId").asLong()).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REVIEW_REQUIRED"));
        gateway.reply(cancelled(gatewayId(checkout), "channel-key-test"));
        mvc.perform(post(COMPLETE, checkout.path("paymentId").asLong()).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("CANCELLED"));
    }

    @Test
    void acceptsTimelyApprovalReceivedAfterTheDeadlineWhileTheSeatIsStillHeld() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        Instant deadline = Instant.now().minus(1, ChronoUnit.MINUTES);
        jdbc.update("UPDATE payments SET payment_deadline = ?, status = 'EXPIRED' WHERE participation_id = ?",
                jdbcTime(deadline), ticket.id());
        gateway.reply(approved(gatewayId(checkout), 860, "channel-key-test", deadline.minusSeconds(1)));

        mvc.perform(webhook(gatewayId(checkout), Instant.now(), true)).andExpect(status().isOk());
        assertThat(paymentStatus(ticket.id())).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("SELECT status FROM participations WHERE id = ?", String.class, ticket.id()))
                .isEqualTo("DEPARTURE_PENDING");
        assertThat(gateway.cancelled).isNull();
    }

    @Test
    void keepsTimelyApprovalForReviewAfterExpiryReleasesTheSeat() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        Instant deadline = Instant.now().minus(1, ChronoUnit.MINUTES);
        jdbc.update("UPDATE payments SET payment_deadline = ? WHERE participation_id = ?", jdbcTime(deadline), ticket.id());
        lifecycle.advance(ticket.projectId());
        assertThat(paymentStatus(ticket.id())).isEqualTo("EXPIRED");
        gateway.reply(approved(gatewayId(checkout), 860, "channel-key-test", deadline.minusSeconds(1)));

        mvc.perform(webhook(gatewayId(checkout), Instant.now(), true)).andExpect(status().isOk());
        mvc.perform(post(COMPLETE, checkout.path("paymentId").asLong()).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REVIEW_REQUIRED"));
        assertThat(gateway.cancelled).isNull();
        assertThat(jdbc.queryForObject("SELECT last_failure_code FROM payments WHERE participation_id = ?",
                String.class, ticket.id())).isEqualTo("CARD_APPROVAL_REVIEW");
        assertThat(jdbc.queryForObject("SELECT status FROM participations WHERE id = ?", String.class, ticket.id()))
                .isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("SELECT current_quantity FROM projects WHERE id = ?", Integer.class, ticket.projectId()))
                .isZero();
    }

    @Test
    void allowsRetryAfterFailureAndUpdatesLaterApproval() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        long paymentId = checkout.path("paymentId").asLong();
        gateway.reply("{\"status\":\"FAILED\"}");
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("FAILED"));
        assertThat(paymentStatus(ticket.id())).isEqualTo("FAILED");
        assertThat(gatewayId(start(ticket))).isEqualTo(gatewayId(checkout));
        gateway.reply(approved(gatewayId(checkout), 860, "channel-key-test"));
        mvc.perform(webhook(gatewayId(checkout), Instant.now(), true)).andExpect(status().isOk());
        assertThat(paymentStatus(ticket.id())).isEqualTo("PAID");
    }

    @Test
    void returnsVerifiedResultsDuringProviderOutagesWithoutConfirmingUnverifiedPayments() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        long paymentId = checkout.path("paymentId").asLong();
        String pgId = gatewayId(checkout);

        gateway.failLookup();
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(webhook(pgId, Instant.now(), true)).andExpect(status().isServiceUnavailable());
        assertThat(paymentStatus(ticket.id())).isEqualTo("WAITING");

        gateway.reply(approved(pgId, 860, "channel-key-test"));
        mvc.perform(webhook(pgId, Instant.now(), true)).andExpect(status().isOk());
        assertThat(paymentStatus(ticket.id())).isEqualTo("PAID");

        gateway.failLookup();
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.paidAt").isNotEmpty());
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", otherFan())).andExpect(status().isNotFound());
        mvc.perform(webhook(pgId, Instant.now(), true)).andExpect(status().isOk());

        mvc.perform(webhook("Transaction.Cancelled", pgId, Instant.now(), true)).andExpect(status().isServiceUnavailable());
        assertThat(paymentStatus(ticket.id())).isEqualTo("PAID");
        gateway.reply(cancelled(pgId, "channel-key-different"));
        mvc.perform(webhook("Transaction.Cancelled", pgId, Instant.now(), true)).andExpect(status().isOk());
        assertThat(paymentStatus(ticket.id())).isEqualTo("PAID");

        var partial = (ObjectNode) json.readTree(cancelled(pgId, "channel-key-test"));
        ((ObjectNode) partial.path("amount")).put("cancelled", 859);
        gateway.reply(partial.toString());
        mvc.perform(webhook("Transaction.Cancelled", pgId, Instant.now(), true)).andExpect(status().isOk());
        assertThat(paymentStatus(ticket.id())).isEqualTo("PAID");

        gateway.reply(cancelled(pgId, "channel-key-test"));
        mvc.perform(webhook("Transaction.Cancelled", pgId, Instant.now(), true)).andExpect(status().isOk());
        assertThat(paymentStatus(ticket.id())).isEqualTo("REFUNDED");
        assertThat(jdbc.queryForObject("SELECT refunded_amount FROM payments WHERE participation_id = ?", Integer.class, ticket.id()))
                .isEqualTo(860);
        assertThat(jdbc.queryForObject("SELECT refunded_at FROM payments WHERE participation_id = ?", LocalDateTime.class, ticket.id()))
                .isNotNull();

        gateway.failLookup();
        mvc.perform(webhook("Transaction.Cancelled", pgId, Instant.now(), true)).andExpect(status().isOk());
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REFUNDED"));
    }

    @Test
    void returnsSameReceiptAmountsAfterRefundWithOnlyVerifiedCardDetails() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        long paymentId = checkout.path("paymentId").asLong();
        String pgId = gatewayId(checkout);
        String title = jdbc.queryForObject("SELECT title FROM projects WHERE id = ?", String.class, ticket.projectId());
        jdbc.update("UPDATE payments SET shipping_tier_quantity = 5 WHERE id = ?", paymentId);

        var paid = (ObjectNode) json.readTree(approved(pgId, 860, "channel-key-test"));
        var method = (ObjectNode) paid.path("method");
        method.put("approvalNumber", "30218841");
        method.putObject("card").put("brand", "VISA").put("number", "4111111111114821");
        gateway.reply(paid.toString());
        mvc.perform(webhook(pgId, Instant.now(), true)).andExpect(status().isOk());

        var paidReceipt = mvc.perform(get(RECEIPT, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentId").value(paymentId))
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.participationId").value(ticket.id()))
                .andExpect(jsonPath("$.data.project.projectId").value(ticket.projectId()))
                .andExpect(jsonPath("$.data.project.title").value(title))
                .andExpect(jsonPath("$.data.countryCode").value("JP"))
                .andExpect(jsonPath("$.data.quantity").value(1))
                .andExpect(jsonPath("$.data.amounts.unitPrice").value(10500))
                .andExpect(jsonPath("$.data.amounts.itemAmount").value(10500))
                .andExpect(jsonPath("$.data.amounts.bundleShippingFee").value(1000))
                .andExpect(jsonPath("$.data.amounts.shippingTierQuantity").value(5))
                .andExpect(jsonPath("$.data.amounts.domesticShippingFee").value(0))
                .andExpect(jsonPath("$.data.amounts.dutiesAndTaxes").value(0))
                .andExpect(jsonPath("$.data.amounts.totalAmount").value(11500))
                .andExpect(jsonPath("$.data.amounts.totalAmountUsd").value(nullValue()))
                .andExpect(jsonPath("$.data.charge.currency").value("USD"))
                .andExpect(jsonPath("$.data.charge.amountMinor").value(860))
                .andExpect(jsonPath("$.data.charge.amount").value(8.60))
                .andExpect(jsonPath("$.data.charge.refundedAmountMinor").value(nullValue()))
                .andExpect(jsonPath("$.data.method.type").value("CARD"))
                .andExpect(jsonPath("$.data.method.brand").value("VISA"))
                .andExpect(jsonPath("$.data.method.last4").value("4821"))
                .andExpect(jsonPath("$.data.approvalNumber").value("30218841"))
                .andExpect(jsonPath("$.data.paidAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        assertThat(paidReceipt).doesNotContain("4111111111114821");

        gateway.reply(cancelled(pgId, "channel-key-test"));
        mvc.perform(webhook("Transaction.Cancelled", pgId, Instant.now(), true)).andExpect(status().isOk());
        mvc.perform(get(RECEIPT, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("REFUNDED"))
                .andExpect(jsonPath("$.data.amounts.totalAmount").value(11500))
                .andExpect(jsonPath("$.data.charge.amountMinor").value(860))
                .andExpect(jsonPath("$.data.charge.refundedAmountMinor").value(860))
                .andExpect(jsonPath("$.data.paidAt").value(json.readTree(paidReceipt).at("/data/paidAt").asText()))
                .andExpect(jsonPath("$.data.method.last4").value(nullValue()))
                .andExpect(jsonPath("$.data.approvalNumber").value(nullValue()));
    }

    @Test
    void restrictsReceiptsToTheFanWhoPaidByCard() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        long paymentId = checkout.path("paymentId").asLong();
        mvc.perform(get(RECEIPT, paymentId)).andExpect(status().isUnauthorized());
        mvc.perform(get(RECEIPT, paymentId).header("Authorization", bearer(saveMember(MemberType.ARTIST))))
                .andExpect(status().isNotFound());
        mvc.perform(get(RECEIPT, 0).header("Authorization", ticket.token())).andExpect(status().isBadRequest());
        mvc.perform(get(RECEIPT, Long.MAX_VALUE).header("Authorization", ticket.token()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PAYMENT404_02"));
        mvc.perform(get(RECEIPT, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PAYMENT404_02"));

        gateway.reply(approved(gatewayId(checkout), 860, "channel-key-test"));
        mvc.perform(webhook(gatewayId(checkout), Instant.now(), true)).andExpect(status().isOk());
        mvc.perform(get(RECEIPT, paymentId).header("Authorization", otherFan()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PAYMENT404_02"));

        jdbc.update("UPDATE payments SET payment_method_type = 'USDC' WHERE id = ?", paymentId);
        mvc.perform(get(RECEIPT, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PAYMENT404_02"));
    }

    @Test
    void returnsLocalReceiptWhenPortOneDetailsAreUnavailableOrDoNotMatch() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        long paymentId = checkout.path("paymentId").asLong();
        String pgId = gatewayId(checkout);
        gateway.reply(approved(pgId, 860, "channel-key-test"));
        mvc.perform(webhook(pgId, Instant.now(), true)).andExpect(status().isOk());

        var mismatched = (ObjectNode) json.readTree(approved(pgId, 861, "channel-key-test"));
        var method = (ObjectNode) mismatched.path("method");
        method.put("approvalNumber", "30218841");
        method.putObject("card").put("brand", "VISA").put("number", "************4821");
        gateway.reply(mismatched.toString());
        mvc.perform(get(RECEIPT, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.amounts.totalAmount").value(11500))
                .andExpect(jsonPath("$.data.method.brand").value(nullValue()))
                .andExpect(jsonPath("$.data.approvalNumber").value(nullValue()));

        gateway.failLookup();
        mvc.perform(get(RECEIPT, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.method.last4").value(nullValue()))
                .andExpect(jsonPath("$.data.approvalNumber").value(nullValue()));
    }

    private String otherFan() {
        return bearer(saveMember(MemberType.FAN));
    }

    @Test
    void keepsUserCancellationAndNeverRestoresTheSeatAfterLateApproval() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                "/api/v1/participations/{id}", ticket.id()).header("Authorization", ticket.token())).andExpect(status().isOk());
        int quantity = jdbc.queryForObject("SELECT current_quantity FROM projects WHERE id = ?", Integer.class, ticket.projectId());
        gateway.reply(approved(gatewayId(checkout), 860, "channel-key-test"));
        mvc.perform(webhook(gatewayId(checkout), Instant.now(), true)).andExpect(status().isOk());
        assertThat(paymentStatus(ticket.id())).isNotEqualTo("PAID");
        assertThat(gateway.cancelled).isEqualTo(gatewayId(checkout));
        assertThat(jdbc.queryForObject("SELECT status FROM participations WHERE id = ?", String.class, ticket.id())).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT current_quantity FROM projects WHERE id = ?", Integer.class, ticket.projectId())).isEqualTo(quantity);
    }

    @Test
    void rejectsNonCardCompletionAndIgnoresOutOfOrderFailureAfterApproval() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        long paymentId = checkout.path("paymentId").asLong();
        jdbc.update("UPDATE payments SET payment_method_type = 'USDC' WHERE id = ?", paymentId);
        gateway.failLookup();
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token())).andExpect(status().isNotFound());
        mvc.perform(webhook(gatewayId(checkout), Instant.now(), true)).andExpect(status().isOk());
        assertThat(paymentStatus(ticket.id())).isEqualTo("WAITING");
        jdbc.update("UPDATE payments SET payment_method_type = 'CARD' WHERE id = ?", paymentId);
        gateway.reply(approved(gatewayId(checkout), 860, "channel-key-test"));
        mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token())).andExpect(status().isOk());
        gateway.reply("{\"status\":\"FAILED\"}");
        mvc.perform(webhook("Transaction.Failed", gatewayId(checkout), Instant.now(), true)).andExpect(status().isOk());
        assertThat(paymentStatus(ticket.id())).isEqualTo("PAID");
        assertThat(gateway.cancelled).isNull();
    }

    @Test
    void exposesCardActionsAndEffectiveDeadlineWithoutCallingTheGateway() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        long paymentId = checkout.path("paymentId").asLong();
        var deadline = Instant.now().plusSeconds(1800).truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("UPDATE projects SET payment_deadline = ? WHERE id = ?", jdbcTime(deadline), ticket.projectId());
        gateway.failLookup();
        mvc.perform(get(START, ticket.id()).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.canPay").value(true))
                .andExpect(jsonPath("$.data.checkoutState").value("WAITING"))
                .andExpect(result -> assertThat(LocalDateTime.parse(json.readTree(result.getResponse().getContentAsString())
                        .at("/data/paymentDeadline").asText()))
                        .isEqualTo(LocalDateTime.ofInstant(deadline, ZoneId.systemDefault())))
                .andExpect(jsonPath("$.data.charge.amountMinor").value(860));
        for (String code : new String[]{"CARD_APPROVAL_REVIEW", "CARD_CANCELLATION_PENDING", "CARD_APPROVAL_CANCELLED"}) {
            jdbc.update("UPDATE payments SET last_failure_code = ? WHERE id = ?", code, paymentId);
            mvc.perform(get(START, ticket.id()).header("Authorization", ticket.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.canPay").value(false))
                    .andExpect(jsonPath("$.data.checkoutState").value(code.endsWith("CANCELLED") ? "CANCELLED" : "REVIEW_REQUIRED"))
                    .andExpect(jsonPath("$.data.pgPayment").value(nullValue()));
            mvc.perform(post(START, ticket.id()).header("Authorization", ticket.token())).andExpect(status().isConflict());
        }
    }

    @Test
    void preservesOrderSnapshotAcrossRegistrationFailureTitleAndLocaleChanges() throws Exception {
        var ticket = payableTicket();
        gateway.failRegistration = true;
        mvc.perform(post(START, ticket.id()).header("Authorization", ticket.token())).andExpect(status().isServiceUnavailable());
        String pgId = jdbc.queryForObject("SELECT pg_payment_id FROM payments WHERE participation_id = ?", String.class, ticket.id());
        jdbc.update("UPDATE projects SET title = 'changed title' WHERE id = ?", ticket.projectId());
        jdbc.update("UPDATE members SET display_currency = 'JPY' WHERE id = (SELECT member_id FROM participations WHERE id = ?)", ticket.id());
        gateway.failRegistration = false;
        var retry = start(ticket);
        assertThat(gatewayId(retry)).isEqualTo(pgId);
        assertThat(retry.at("/pgPayment/orderName").asText()).isEqualTo("테스트 키링");
        assertThat(jdbc.queryForObject("SELECT checkout_store_id FROM payments WHERE participation_id = ?", String.class, ticket.id()))
                .isEqualTo("store-test");
        jdbc.update("UPDATE payments SET checkout_channel_key = 'old-channel' WHERE participation_id = ?", ticket.id());
        mvc.perform(post(START, ticket.id()).header("Authorization", ticket.token())).andExpect(status().isServiceUnavailable());
    }

    @Test
    void serializesConcurrentStartsAndCompletionWithWebhook() throws Exception {
        var ticket = payableTicket();
        try (var workers = Executors.newFixedThreadPool(2)) {
            Callable<JsonNode> request = () -> start(ticket);
            var first = workers.submit(request);
            var second = workers.submit(request);
            JsonNode checkout = first.get(20, TimeUnit.SECONDS);
            assertThat(second.get(20, TimeUnit.SECONDS).path("pgPayment")).isEqualTo(checkout.path("pgPayment"));
            gateway.reply(approved(gatewayId(checkout), 860, "channel-key-test"));
            long paymentId = checkout.path("paymentId").asLong();
            var completed = workers.submit(() -> mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("PAID")));
            var notified = workers.submit(() -> mvc.perform(webhook(gatewayId(checkout), Instant.now(), true)).andExpect(status().isOk()));
            completed.get(20, TimeUnit.SECONDS);
            notified.get(20, TimeUnit.SECONDS);
            assertThat(paymentStatus(ticket.id())).isEqualTo("PAID");
            mvc.perform(get("/api/v1/participations/{id}", ticket.id()).header("Authorization", ticket.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.payment.paymentId").value(paymentId));
            mvc.perform(get(START, ticket.id()).header("Authorization", ticket.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.checkoutState").value("PAID"))
                    .andExpect(jsonPath("$.data.canPay").value(false));
        }
    }

    @Test
    void keepsRefundWhenAnEarlierApprovalLookupFinishesLast() throws Exception {
        var ticket = payableTicket();
        var checkout = start(ticket);
        String pgId = gatewayId(checkout);
        long paymentId = checkout.path("paymentId").asLong();
        gateway.reply(approved(pgId, 860, "channel-key-test"));
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        gateway.nextLookup.set(() -> {
            entered.countDown();
            try { assertThat(release.await(15, TimeUnit.SECONDS)).isTrue(); }
            catch (InterruptedException e) { throw new IllegalStateException(e); }
        });
        try (var workers = Executors.newSingleThreadExecutor()) {
            var earlier = workers.submit(() -> mvc.perform(post(COMPLETE, paymentId).header("Authorization", ticket.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REFUNDED")));
            try {
                assertThat(entered.await(15, TimeUnit.SECONDS)).isTrue();
                var refund = (ObjectNode) json.readTree(cancelled(pgId, "channel-key-test"));
                refund.put("paidAt", Instant.now().minusSeconds(2).toString());
                gateway.reply(refund.toString());
                mvc.perform(webhook("Transaction.Cancelled", pgId, Instant.now(), true)).andExpect(status().isOk());
            } finally { release.countDown(); }
            earlier.get(20, TimeUnit.SECONDS);
        }
        assertThat(paymentStatus(ticket.id())).isEqualTo("REFUNDED");
        gateway.failLookup();
        mvc.perform(get(RECEIPT, paymentId).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.charge.refundedAmountMinor").value(860));
        assertThat(gateway.cancelled).isNull();
    }

    @Test
    void neverTreatsUnverifiedCancellationAsCompleted() throws Exception {
        for (String invalid : new String[]{"currency", "amount", "time"}) {
            var ticket = payableTicket();
            var checkout = start(ticket);
            var response = (ObjectNode) json.readTree(cancelled(gatewayId(checkout), "channel-key-test"));
            if (invalid.equals("currency")) response.put("currency", "KRW");
            if (invalid.equals("amount")) ((ObjectNode) response.path("amount")).put("cancelled", 859);
            if (invalid.equals("time")) response.put("cancelledAt", Instant.now().plusSeconds(300).toString());
            gateway.reply(response.toString());
            mvc.perform(post(COMPLETE, checkout.path("paymentId").asLong()).header("Authorization", ticket.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REVIEW_REQUIRED"));
            assertThat(paymentStatus(ticket.id())).isEqualTo("WAITING");
            assertThat(gateway.cancelled).isNull();
        }
    }

    @Test
    void phpDisplayPreferenceDoesNotChangeTheUsdChargeOrRetryOrder() throws Exception {
        var ticket = payableTicket();
        jdbc.update("UPDATE members SET display_currency = 'PHP' WHERE id = (SELECT member_id FROM participations WHERE id = ?)", ticket.id());
        var first = start(ticket);
        assertThat(first.at("/pgPayment/currency").asText()).isEqualTo("USD");
        assertThat(json.readTree(gateway.registered.body()).path("currency").asText()).isEqualTo("USD");
        mvc.perform(get(START, ticket.id()).header("Authorization", ticket.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayAmounts.totalAmount.currency").value("PHP"))
                .andExpect(jsonPath("$.data.charge.currency").value("USD"))
                .andExpect(jsonPath("$.data.charge.amountMinor").value(860));
        jdbc.update("UPDATE members SET display_currency = 'USD' WHERE id = (SELECT member_id FROM participations WHERE id = ?)", ticket.id());
        assertThat(start(ticket).path("pgPayment")).isEqualTo(first.path("pgPayment"));
        assertThat(jdbc.queryForObject("SELECT currency FROM payments WHERE participation_id = ?", String.class, ticket.id()))
                .isEqualTo("KRW");
    }

    @Test
    void countrySelectsCheckoutLanguageWithoutChangingOrderOrCharge() throws Exception {
        var ticket = payableTicket(); // boarding destination remains JP throughout
        Long member = jdbc.queryForObject("SELECT member_id FROM participations WHERE id=?", Long.class, ticket.id());
        String order = null;
        for (var entry : java.util.Map.of("KR", "KO_KR", "JP", "JA_JP", "US", "EN_US", "PH", "EN_US").entrySet()) {
            // Country controls this checkout UI; preferred app language and shipping country do not.
            jdbc.update("UPDATE members SET country_code=?,preferred_language='ja' WHERE id=?", entry.getKey(), member);
            var result = start(ticket);
            assertThat(result.at("/pgPayment/locale").asText()).isEqualTo(entry.getValue());
            if (order == null) order = gatewayId(result);
            assertThat(gatewayId(result)).isEqualTo(order);
            assertThat(result.at("/pgPayment/currency").asText()).isEqualTo("USD");
            assertThat(json.readTree(gateway.registered.body()).size()).isEqualTo(3); // unchanged pre-registration contract
            jdbc.update("UPDATE payments SET status='ACTION_REQUIRED' WHERE participation_id=?", ticket.id());
            mvc.perform(get(START, ticket.id()).header("Authorization", ticket.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.countryCode").value("JP"))
                    .andExpect(jsonPath("$.data.pgPayment.locale").value(entry.getValue()));
        }
        jdbc.update("UPDATE members SET country_code=null WHERE id=?", member);
        assertThat(start(ticket).at("/pgPayment/locale").asText()).isEqualTo("EN_US");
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
        return new Ticket(id, project, bearer(fan));
    }

    // JDBC fixture inserts use the same wall time as Hibernate's timestamp mapping.
    private LocalDateTime jdbcTime(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneId.of(jdbcTimeZone));
    }

    private JsonNode start(Ticket ticket) throws Exception {
        ResultActions result = mvc.perform(post(START, ticket.id()).header("Authorization", ticket.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pgPayment.totalAmount").value(860));
        return json.readTree(result.andReturn().getResponse().getContentAsString()).path("data");
    }

    private static String gatewayId(JsonNode checkout) {
        return checkout.path("pgPayment").path("paymentId").asText();
    }

    private String paymentStatus(long ticketId) {
        return jdbc.queryForObject("SELECT status FROM payments WHERE participation_id = ?", String.class, ticketId);
    }

    private static String approved(String id, int amount, String channel) {
        return approved(id, amount, channel, Instant.now().minusSeconds(1));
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

    private static MockHttpServletRequestBuilder webhook(String pgId, Instant sentAt, boolean valid) throws Exception {
        return webhook("Transaction.Paid", pgId, sentAt, valid);
    }

    private static MockHttpServletRequestBuilder webhook(String type, String pgId, Instant sentAt, boolean valid) throws Exception {
        String body = """
                { "type": "%s", "data": { "storeId": "store-test", "paymentId": "%s" } }
                """.formatted(type, pgId);
        String id = "message-fixture";
        String stamp = Long.toString(sentAt.getEpochSecond());
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("webhook-fixture".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = Base64.getEncoder().encodeToString(
                mac.doFinal((id + "." + stamp + "." + body).getBytes(StandardCharsets.UTF_8)));
        return post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("webhook-id", id).header("webhook-timestamp", stamp)
                .header("webhook-signature", valid ? "v1," + signature : "v1,invalid");
    }

    private record Ticket(long id, long projectId, String token) {}

    @TestConfiguration(proxyBeanMethods = false)
    static class GatewayConfig {
        @Bean GatewayFixture gatewayFixture() {
            return new GatewayFixture();
        }

        @Bean RestClientCustomizer gatewayMock(GatewayFixture fixture) {
            return builder -> builder.requestInterceptor((request, body, execution) -> {
                assertThat(request.getURI().getHost()).isEqualTo("api.portone.io");
                assertThat(request.getHeaders().getFirst("Authorization")).isEqualTo("PortOne api-secret-test");
                if (request.getMethod() == HttpMethod.POST) {
                    String path = request.getURI().getPath();
                    if (path.endsWith("/cancel")) {
                        fixture.cancel(request);
                    } else {
                        fixture.register(request, new String(body, StandardCharsets.UTF_8));
                    }
                    return fixture.failRegistration && !path.endsWith("/cancel")
                            ? new MockClientHttpResponse(new byte[0], HttpStatus.SERVICE_UNAVAILABLE) : reply("{}");
                }
                assertThat(request.getURI().getQuery()).isEqualTo("storeId=store-test");
                return fixture.lookup();
            });
        }

        private static MockClientHttpResponse reply(String body) {
            var response = new MockClientHttpResponse(body.getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            return response;
        }
    }

    static class GatewayFixture {
        private String response;
        private boolean lookupUnavailable;
        Registration registered;
        String cancelled;
        boolean failRegistration;
        final AtomicReference<Runnable> nextLookup = new AtomicReference<>();

        void register(HttpRequest request, String body) {
            assertThat(request.getURI().getPath()).endsWith("/pre-register");
            registered = new Registration(request.getHeaders().getFirst("Idempotency-Key"), body);
        }

        void reply(String response) {
            this.response = response;
            lookupUnavailable = false;
        }

        void failLookup() {
            lookupUnavailable = true;
        }

        MockClientHttpResponse lookup() {
            String captured = response;
            Runnable gate = nextLookup.getAndSet(null);
            if (gate != null) gate.run();
            return lookupUnavailable ? new MockClientHttpResponse(new byte[0], HttpStatus.SERVICE_UNAVAILABLE)
                    : GatewayConfig.reply(captured);
        }

        void cancel(HttpRequest request) {
            cancelled = request.getURI().getPath().split("/")[2];
            assertThat(request.getHeaders().getFirst("Idempotency-Key")).isEqualTo("\"cancel" + cancelled + "\"");
        }
    }

    private record Registration(String idempotencyKey, String body) {}
}
