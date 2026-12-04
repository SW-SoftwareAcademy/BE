package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import com.jogakbo.domain.web3.service.EscrowSyncService;
import com.jogakbo.domain.web3.service.Web3InternalAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 6번·12번: 지갑 · 결제 요청 · 구매자 행동 · 운영 기록. Circle 과 Base Sepolia RPC 는 모의한다. */
@Import({Web3EscrowIntegrationTest.Gateway.class, Web3SafePaymentIntegrationTest.Circle.class})
@TestPropertySource(properties = {"WEB3_SYNC_ENABLED=true", "WEB3_RPC_URL=https://rpc.web3.test", "WEB3_START_BLOCK=90",
        "CIRCLE_API_KEY=" + CircleStub.API_KEY,
        "WEB3_INTERNAL_SECRET=" + Web3SafePaymentIntegrationTest.SECRET,
        "WEB3_RECEIPT_TIMEOUT_MS=3000", "WEB3_RECEIPT_POLL_MS=10", "app.exchange.krw-per-usd=1000",
        "app.participation.scheduling-enabled=false", "app.settlement.repair-enabled=false",
        "app.files.storage-directory=build/test-web3-files"})
class Web3SafePaymentIntegrationTest extends AppFeedbackTestSupport {
    static final String SECRET = "test-only-web3-internal-secret-000000000000";
    private static final BigInteger AMOUNT = BigInteger.valueOf(11_500_000);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};

    @DynamicPropertySource static void operatorKey(DynamicPropertyRegistry registry) {
        registry.add("OPERATOR_PRIVATE_KEY", () -> SimulatedTransaction.TEST_OPERATOR_KEY);
        registry.add("WEB3_AUTO_CONFIRM_PRIVATE_KEY", () -> SimulatedTransaction.TEST_AUTO_CONFIRM_KEY);
    }

    @Autowired Web3EscrowIntegrationTest.Fixture chain;
    @Autowired CircleStub circle;
    @Autowired EscrowOrderRepository orders;
    @Autowired EscrowSyncService sync;
    @Autowired com.jogakbo.domain.web3.service.EscrowOperatorService operations;
    @Autowired com.jogakbo.domain.member.repository.MemberRepository accounts;

    private static final String PASS = "0x1039d81e29bd06592962194ee6ba5e29e44be854";
    private static final String PASS_BASE = "https://api.timeto.asia/api/v1/web3/passes/";

    @BeforeEach void reset() {
        chain.reset();
        chain.passContract = PASS;
        chain.passBaseUri = PASS_BASE;
    }

    /** USDC 결제 대기 뱃표와 지갑 로그인까지 마친 구매자. 등록된 에스크로 주문은 없다. */
    record Case(long project, long ticket, Member fan, String auth, String token, String buyer, String artist,
                LocalDate shipping) {}

    Case prepare() {
        long project = saveProject("PAYMENT", 0);
        var fan = saveMember(MemberType.FAN);
        destination(project, "JP", 1);
        long ticket = ticketWithPayment(project, fan, "JP", 1, "PAYMENT_PENDING", "WAITING");
        var shipping = LocalDate.now().plusDays(30);
        jdbc.update("update projects set current_quantity=1,goal_quantity=1,goal_amount=10000,payment_opened_at=?,payment_deadline=?,expected_shipping_date=? where id=?",
                db(LocalDateTime.now().minusHours(1)), db(LocalDateTime.now().plusDays(1)), shipping, project);
        jdbc.update("update participations set payment_method_type='USDC' where id=?", ticket);
        jdbc.update("update payments set payment_method_type='USDC',total_amount_usdc=null,payment_deadline=? where participation_id=?",
                db(LocalDateTime.now().plusHours(1)), ticket);
        String buyer = address(), artist = address();
        long artistMember = jdbc.queryForObject("select a.member_id from artists a join projects p on p.artist_id=a.id where p.id=?",
                Long.class, project);
        wallet(artistMember, artist);
        String token = "token-" + UUID.randomUUID();
        circle.wallets.put(token, new CircleStub.Wallet("wallet-" + UUID.randomUUID(), buyer, "20", "0.004"));
        return new Case(project, ticket, fan, bearer(fan), token, buyer, artist, shipping);
    }

    @Test void walletSessionCreationAndBindingFollowTheAppContract() throws Exception {
        var c = prepare();
        for (int attempt = 0; attempt < 2; attempt++) {
            var session = data(post("/api/v1/web3/wallets/session").header("Authorization", c.auth), 200);
            assertThat(session.get("userToken").asText()).isEqualTo("pin-jogakbo-member-" + c.fan.getId());
            assertThat(session.get("encryptionKey").asText()).isNotBlank();
        }
        var created = data(withToken(post("/api/v1/web3/wallets"), c), 200);
        assertThat(created.get("alreadyInitialized").asBoolean()).isFalse();
        assertThat(created.get("challengeId").asText()).startsWith("init-");
        var again = data(withToken(post("/api/v1/web3/wallets"), c), 200);
        assertThat(again.get("alreadyInitialized").asBoolean()).isTrue();
        assertThat(again.get("challengeId").isNull()).isTrue();

        var me = data(withToken(get("/api/v1/web3/wallets/me"), c), 200);
        assertThat(me.get("address").asText()).isEqualTo(c.buyer);
        assertThat(me.get("blockchain").asText()).isEqualTo("BASE-SEPOLIA");
        data(withToken(get("/api/v1/web3/wallets/me"), c), 200);
        assertThat(jdbc.queryForObject("select address from wallets where member_id=?", String.class, c.fan.getId()))
                .isEqualTo(c.buyer);

        // 같은 지갑을 다른 회원이 쓰면 403, 이미 다른 지갑이 있으면 409(덮어쓰지 않음)
        var other = saveMember(MemberType.FAN);
        code(get("/api/v1/web3/wallets/me").header("Authorization", bearer(other)).header("X-Circle-User-Token", c.token), 403, "WEB3_403_01");
        String second = "token-" + UUID.randomUUID();
        circle.wallets.put(second, new CircleStub.Wallet("wallet-second", address(), "1", "0"));
        code(get("/api/v1/web3/wallets/me").header("Authorization", c.auth).header("X-Circle-User-Token", second), 409, "WEB3_409_01");
        var seeded = saveMember(MemberType.FAN);
        wallet(seeded.getId(), address(), "DEMO_TESTNET");
        String third = "token-" + UUID.randomUUID();
        circle.wallets.put(third, new CircleStub.Wallet("wallet-third", address(), "1", "0"));
        code(get("/api/v1/web3/wallets/me").header("Authorization", bearer(seeded)).header("X-Circle-User-Token", third), 409, "WEB3_409_01");

        code(get("/api/v1/web3/wallets/me").header("Authorization", c.auth).header("X-Circle-User-Token", "token-none"), 404, "WEB3_404_01");
        code(get("/api/v1/web3/wallets/me").header("Authorization", c.auth), 401, "WEB3_401_02");
        code(get("/api/v1/web3/wallets/me").header("Authorization", c.auth).header("X-Circle-User-Token", "expired-token"), 401, "WEB3_401_02");
        code(post("/api/v1/web3/wallets/session"), 401, "WEB3_401_01");
        code(email(c, "someone@example.test"), 403, "WEB3_403_01");
        code(email(c, "not-an-email"), 400, "WEB3_400_01");
        code(post("/api/v1/web3/wallets/email-otp").header("Authorization", c.auth).contentType(MediaType.APPLICATION_JSON)
                .content("{"), 400, "WEB3_400_01");
        assertThat(data(email(c, c.fan.getEmail().toUpperCase()), 200).get("otpToken").asText()).isEqualTo("otp");
        mvc.perform(options("/api/v1/web3/wallets/me").header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "GET").header("Access-Control-Request-Headers", "X-Circle-User-Token"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Headers", "X-Circle-User-Token"));
    }

    @Test void paymentRequestRegistersTheOrderFromServerDataAndCompletesOnlyByEvent() throws Exception {
        var c = prepare();
        var before = data(get("/api/v1/participations/{id}/payment", c.ticket).header("Authorization", c.auth), 200);
        assertThat(before.get("artistWalletAddress").asText()).isEqualTo(c.artist);
        assertThat(OffsetDateTime.parse(before.get("shipDeadline").asText()))
                .isEqualTo(c.shipping.atTime(23, 59, 59).atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime());
        var empty = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200);
        assertThat(empty.get("state").asText()).isEqualTo("NONE");
        assertThat(empty.get("amount").isNull()).isTrue();
        assertThat(empty.get("nextActions").toString()).isEqualTo("[\"PAY\"]");

        String key = UUID.randomUUID().toString();
        var first = data(pay(c, key), 200);
        String orderId = EscrowAbi.orderId(c.ticket);
        assertThat(first.get("orderId").asText()).isEqualTo(orderId);
        assertThat(first.get("amount").asText()).isEqualTo("11500000");
        assertThat(first.get("shipDeadline").asText()).isEqualTo(c.shipping + "T23:59:59+09:00");
        assertThat(first.get("challengeIds")).hasSize(2);
        assertThat(circle.signatures(c.token)).containsExactly("approve(address,uint256)", "deposit(bytes32)");
        var approve = circle.challenges.stream().filter(row -> row.path("userToken").asText().equals(c.token)).findFirst().orElseThrow();
        assertThat(approve.path("contractAddress").asText()).isEqualToIgnoringCase("0x036CbD53842c5426634e7929541eC2318f3dCF7e");
        assertThat(approve.path("abiParameters").get(0).asText()).isEqualTo(Web3EscrowIntegrationTest.CONTRACT);
        assertThat(approve.path("abiParameters").get(1).asText()).isEqualTo("11500000");
        assertThat(chain.sent).hasSize(1);
        var transaction = chain.sent.getFirst().decoded();
        assertThat(transaction.to()).isEqualTo(Web3EscrowIntegrationTest.CONTRACT);
        assertThat(transaction.value()).isZero();
        assertThat(transaction.input()).contains(c.buyer.substring(2), c.artist.substring(2), "%064x".formatted(AMOUNT));
        var order = orders.findByParticipationId(c.ticket).orElseThrow();
        assertThat(order.getCreateTxHash()).isEqualTo(chain.sent.getFirst().hash());
        assertThat(jdbc.queryForObject("select total_amount_usdc from payments where participation_id=?", java.math.BigDecimal.class, c.ticket))
                .isEqualByComparingTo("11.5");
        assertThat(paymentStatus(c)).isEqualTo("WAITING");

        // 같은 키는 첫 응답, 새 키는 등록을 반복하지 않고 챌린지만 새로 만든다
        assertThat(data(pay(c, key), 200)).isEqualTo(first);
        assertThat(circle.signatures(c.token)).hasSize(2);
        var fresh = data(pay(c, UUID.randomUUID().toString()), 200);
        assertThat(fresh.get("challengeIds")).isNotEqualTo(first.get("challengeIds"));
        assertThat(chain.sent).hasSize(1);

        var pending = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200);
        assertThat(pending.get("state").asText()).isEqualTo("CREATED");
        assertThat(pending.get("pending").get("kind").asText()).isEqualTo("DEPOSIT");
        assertThat(pending.get("pending").get("challengeId").asText()).isEqualTo(fresh.get("challengeIds").get(1).asText());
        assertThat(pending.get("nextActions").toString()).isEqualTo("[\"PAY\"]");

        // 아직 확인 블록 전의 예치는 FUNDED 로 확정하지 않는다
        event(c, "Deposited(bytes32,address,uint256)", chain.tip + 1, "%064x".formatted(AMOUNT), c.buyer);
        chain.tip += 1;
        assertThat(data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200)
                .get("state").asText()).isEqualTo("CREATED");
        assertThat(paymentStatus(c)).isEqualTo("WAITING");
        chain.tip += 3;
        var funded = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200);
        assertThat(funded.get("state").asText()).isEqualTo("FUNDED");
        assertThat(funded.get("pending").isNull()).isTrue();
        assertThat(paymentStatus(c)).isEqualTo("PAID");
        code(pay(c, UUID.randomUUID().toString()), 409, "WEB3_409_01");
        assertThat(chain.sent).hasSize(1);

        // 예치 거래만 DEPOSIT 으로, USDC 일반 이체는 TRANSFER 로. approve · 가스 ETH · 다른 토큰은 빼고 보여 준다
        String deposit = funded.get("transactions").get(1).get("txHash").asText();
        var wallet = circle.wallets.get(c.token);
        circle.transactions.put(wallet.id(), List.of(
                activity(deposit, "CONTRACT_EXECUTION", "OUTBOUND", null, null, "COMPLETE"),
                activity("0x" + "a".repeat(64), "CONTRACT_EXECUTION", "OUTBOUND", null, null, "COMPLETE"),
                activity("0x" + "b".repeat(64), "TRANSFER", "INBOUND", "usdc-token", "20", "CONFIRMED"),
                activity("0x" + "c".repeat(64), "TRANSFER", "INBOUND", "eth-token", "0.004", "COMPLETE"),
                activity("0x" + "d".repeat(64), "TRANSFER", "OUTBOUND", "other-token", "5", "COMPLETE")));
        var history = data(withToken(get("/api/v1/web3/wallets/me/transactions"), c), 200);
        assertThat(history.get("pageInfo").get("totalElements").asInt()).isEqualTo(2);
        var escrow = history.get("content").get(0);
        assertThat(escrow.get("kind").asText()).isEqualTo("DEPOSIT");
        assertThat(escrow.get("direction").asText()).isEqualTo("OUT");
        assertThat(escrow.get("amount").asText()).isEqualTo("11500000");
        assertThat(escrow.get("participationId").asLong()).isEqualTo(c.ticket);
        assertThat(escrow.get("createdAt").asText()).isEqualTo("2026-11-26T14:00:00+09:00");
        var transfer = history.get("content").get(1);
        assertThat(transfer.get("kind").asText()).isEqualTo("TRANSFER");
        assertThat(transfer.get("amount").asText()).isEqualTo("20000000");
        assertThat(transfer.get("participationId").isNull()).isTrue();
        assertThat(data(withToken(get("/api/v1/web3/wallets/me/transactions?page=1&size=1"), c), 200).get("content")).hasSize(1);
        code(withToken(get("/api/v1/web3/wallets/me/transactions?size=51"), c), 400, "WEB3_400_01");
        var balance = data(withToken(get("/api/v1/web3/wallets/me/balance"), c), 200);
        assertThat(balance.get("amount").asText()).isEqualTo("20000000");
        assertThat(balance.get("gasAmount").asText()).isEqualTo("4000000000000000");
    }

    @Test void paymentRequestRefusesInvalidConditionsWithoutOperatorTransactions() throws Exception {
        var c = prepare();
        code(withToken(post("/api/v1/web3/orders/{id}/payment-request", c.ticket), c), 400, "WEB3_400_01");
        var other = saveMember(MemberType.FAN);
        code(post("/api/v1/web3/orders/{id}/payment-request", c.ticket).header("Authorization", bearer(other))
                .header("X-Circle-User-Token", c.token).header("Idempotency-Key", UUID.randomUUID().toString()), 403, "WEB3_403_01");
        code(withToken(post("/api/v1/web3/orders/{id}/payment-request", 99999999), c)
                .header("Idempotency-Key", UUID.randomUUID().toString()), 404, "WEB3_404_01");

        var wallet = circle.wallets.get(c.token);
        circle.wallets.put(c.token, new CircleStub.Wallet(wallet.id(), wallet.address(), "11.499999", "0.004"));
        var short_ = body(pay(c, UUID.randomUUID().toString()), 422);
        assertThat(short_.get("code").asText()).isEqualTo("WEB3_422_01");
        assertThat(short_.get("data").get("required").asText()).isEqualTo("11500000");
        assertThat(short_.get("data").get("balance").asText()).isEqualTo("11499999");
        circle.wallets.put(c.token, wallet);

        jdbc.update("update payments set payment_deadline=? where participation_id=?", db(LocalDateTime.now().minusMinutes(1)), c.ticket);
        code(pay(c, UUID.randomUUID().toString()), 409, "WEB3_409_01");
        jdbc.update("update payments set payment_deadline=?,payment_method_type='CARD' where participation_id=?",
                db(LocalDateTime.now().plusHours(1)), c.ticket);
        code(pay(c, UUID.randomUUID().toString()), 409, "WEB3_409_01");
        assertThat(chain.sent).isEmpty();
        assertThat(circle.signatures(c.token)).isEmpty();

        var missing = prepare();
        jdbc.update("delete from wallets where address=?", missing.artist);
        var refused = body(pay(missing, UUID.randomUUID().toString()), 409);
        assertThat(refused.get("data").get("reason").asText()).isEqualTo("ARTIST_WALLET_REQUIRED");
        assertThat(orders.findByParticipationId(missing.ticket)).isEmpty();
        var payment = data(get("/api/v1/participations/{id}/payment", missing.ticket).header("Authorization", missing.auth), 200);
        assertThat(payment.get("artistWalletAddress").isNull()).isTrue();

        // 계약이 거절하면 보내지 않고, 같은 키로 다시 시도할 수 있다
        var rejected = prepare();
        String key = UUID.randomUUID().toString();
        chain.rejectCalls = true;
        code(pay(rejected, key), 503, "WEB3_503_01");
        assertThat(chain.sent).isEmpty();
        chain.rejectCalls = false;
        data(pay(rejected, key), 200);
        assertThat(chain.sent).hasSize(1);
        var another = prepare();
        code(pay(another.auth, another.token, another.ticket, key), 200, "SUCCESS");
        code(pay(rejected.auth, rejected.token, another.ticket, key), 409, "WEB3_409_01");
    }

    @Test void sameIdempotencyKeyCannotBeReusedForAnotherRequest() throws Exception {
        var c = prepare();
        String key = UUID.randomUUID().toString();
        data(pay(c, key), 200);
        code(withToken(post("/api/v1/web3/orders/{id}/refund-request", c.ticket), c).header("Idempotency-Key", key),
                409, "WEB3_409_01");
    }

    @Test void concurrentPaymentRequestsRegisterTheOrderOnce() throws Exception {
        var c = prepare();
        data(withToken(get("/api/v1/web3/wallets/me"), c), 200);
        var start = new CountDownLatch(1);
        java.util.concurrent.Callable<Integer> run = () -> {
            start.await();
            return mvc.perform(pay(c, UUID.randomUUID().toString())).andReturn().getResponse().getStatus();
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(run);
            var second = pool.submit(run);
            start.countDown();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS))).containsOnly(200);
        }
        assertThat(chain.sent).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from web3_escrow_orders where participation_id=?", Long.class, c.ticket)).isEqualTo(1);
    }

    @Test void shipmentDisputeAndResolutionKeepRolesAndEvidencePrivate() throws Exception {
        var c = prepare();
        String admin = admin();
        code(shipment(admin, c.ticket, UUID.randomUUID().toString()), 404, "WEB3_404_01");
        data(pay(c, UUID.randomUUID().toString()), 200);
        code(shipment(admin, c.ticket, UUID.randomUUID().toString()), 409, "WEB3_409_01");
        deposit(c);
        code(shipment(c.auth, c.ticket, UUID.randomUUID().toString()), 403, "WEB3_403_01");
        var early = body(action(c, "receipt-confirmation"), 409);
        assertThat(early.get("data").get("state").asText()).isEqualTo("FUNDED");
        code(action(c, "refund-request"), 409, "WEB3_409_01");
        code(dispute(c, UUID.randomUUID().toString(), "빈 상자", PNG), 409, "WEB3_409_01");

        String key = UUID.randomUUID().toString();
        var shipped = data(shipment(admin, c.ticket, key), 200);
        assertThat(shipped.get("state").asText()).isEqualTo("SHIPPED");
        assertThat(data(shipment(admin, c.ticket, key), 200)).isEqualTo(shipped);
        assertThat(chain.sent).hasSize(2);
        assertThat(jdbc.queryForObject("select tracking_number from web3_operator_records where participation_id=?", String.class, c.ticket))
                .isEqualTo("EE123456789KR");
        var state = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200);
        assertThat(state.get("state").asText()).isEqualTo("SHIPPED");
        assertThat(state.get("nextActions").toString()).isEqualTo("[\"CONFIRM_RECEIPT\",\"DISPUTE\"]");
        assertThat(data(action(c, "receipt-confirmation"), 200).get("challengeId").asText()).startsWith("challenge-");

        code(dispute(c, UUID.randomUUID().toString(), " ", PNG), 400, "WEB3_400_01");
        code(dispute(c, UUID.randomUUID().toString(), "가".repeat(1001), PNG), 400, "WEB3_400_01");
        code(dispute(c, UUID.randomUUID().toString(), "빈 상자", "plain text".getBytes()), 400, "WEB3_400_01");
        String disputeKey = UUID.randomUUID().toString();
        var opened = data(dispute(c, disputeKey, "빈 상자", PNG), 200);
        assertThat(data(dispute(c, disputeKey, "빈 상자", PNG), 200)).isEqualTo(opened);
        code(dispute(c, disputeKey, "다른 설명", PNG), 409, "WEB3_409_01");
        assertThat(jdbc.queryForObject("select count(*) from web3_dispute_evidence where participation_id=?", Long.class, c.ticket)).isEqualTo(1);
        String photo = jdbc.queryForObject("select photo_keys from web3_dispute_evidence where participation_id=?", String.class, c.ticket);
        assertThat(java.nio.file.Files.readAllBytes(java.nio.file.Path.of("build/test-web3-files", photo))).isEqualTo(PNG);
        mvc.perform(get("/api/v1/files/{key}", photo)).andExpect(status().isNotFound());
        assertThat(circle.signatures(c.token)).containsSubsequence("confirmReceipt(bytes32)", "openDispute(bytes32)");

        code(resolution(admin, c.ticket, true, "빈 상자 사진 확인"), 409, "WEB3_409_01");
        event(c, "DisputeOpened(bytes32,address)", chain.tip + 1, "", c.buyer);
        chain.tip += 3;
        code(resolution(admin, c.ticket, true, " "), 400, "WEB3_400_01");
        code(resolution(c.auth, c.ticket, true, "빈 상자 사진 확인"), 403, "WEB3_403_01");
        var resolved = data(resolution(admin, c.ticket, true, "빈 상자 사진 확인"), 200);
        assertThat(resolved.get("state").asText()).isEqualTo("REFUNDED");
        assertThat(data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200)
                .get("state").asText()).isEqualTo("REFUNDED");
        assertThat(paymentStatus(c)).isEqualTo("REFUNDED");
    }

    @Test void deliveryRecordOpensTheConfirmWindowAndLateDisputesAreRefused() throws Exception {
        var c = prepare();
        String admin = admin();
        code(delivery(admin, c.ticket, UUID.randomUUID().toString()), 404, "WEB3_404_01");
        data(pay(c, UUID.randomUUID().toString()), 200);
        deposit(c);
        var funded = body(delivery(admin, c.ticket, UUID.randomUUID().toString()), 409).get("data");
        assertThat(funded.get("state").asText()).isEqualTo("FUNDED");
        assertThat(funded.get("deliveredAt").isNull()).isTrue();
        data(shipment(admin, c.ticket, UUID.randomUUID().toString()), 200);
        var notDelivered = body(autoConfirmation(admin, c.ticket), 409).get("data");
        assertThat(notDelivered.get("autoConfirmAt").isNull()).isTrue();
        code(delivery(c.auth, c.ticket, UUID.randomUUID().toString()), 403, "WEB3_403_01");
        code(delivery(admin, c.ticket, UUID.randomUUID().toString(), OffsetDateTime.now().plusMinutes(5)), 400, "WEB3_400_01");
        assertThat(chain.sent).hasSize(2);

        String key = UUID.randomUUID().toString();
        var courier = OffsetDateTime.now().minusHours(1).withNano(0);
        var delivered = data(delivery(admin, c.ticket, key, courier), 200);
        assertThat(delivered.get("state").asText()).isEqualTo("SHIPPED");
        var deliveredAt = OffsetDateTime.parse(delivered.get("deliveredAt").asText());
        var autoConfirmAt = OffsetDateTime.parse(delivered.get("autoConfirmAt").asText());
        assertThat(java.time.Duration.between(deliveredAt, autoConfirmAt)).isEqualTo(java.time.Duration.ofDays(5));
        assertThat(data(delivery(admin, c.ticket, key, courier), 200)).isEqualTo(delivered);
        assertThat(chain.sent).hasSize(3);
        assertThat(chain.sent.getLast().decoded().signedBy()).isEqualTo(SimulatedTransaction.TEST_OPERATOR_KEY);
        assertThat(jdbc.queryForObject("select count(*) from web3_operator_records where participation_id=? and kind='DELIVERY' and picked_up_at is not null",
                Long.class, c.ticket)).isEqualTo(1);
        var twice = body(delivery(admin, c.ticket, UUID.randomUUID().toString()), 409).get("data");
        assertThat(twice.get("deliveredAt").asText()).isNotBlank();

        var open = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200);
        assertThat(OffsetDateTime.parse(open.get("deliveredAt").asText())).isEqualTo(deliveredAt);
        assertThat(OffsetDateTime.parse(open.get("autoConfirmAt").asText())).isEqualTo(autoConfirmAt);
        assertThat(open.get("nextActions").toString()).isEqualTo("[\"CONFIRM_RECEIPT\",\"DISPUTE\"]");
        var early = body(autoConfirmation(admin, c.ticket), 409).get("data");
        assertThat(OffsetDateTime.parse(early.get("autoConfirmAt").asText())).isEqualTo(autoConfirmAt);

        chain.pass(EscrowAbi.CONFIRM_WINDOW_SECONDS + 60);
        var closed = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200);
        assertThat(closed.get("state").asText()).isEqualTo("SHIPPED");
        assertThat(closed.get("nextActions").toString()).isEqualTo("[\"CONFIRM_RECEIPT\"]");
        var late = body(dispute(c, UUID.randomUUID().toString(), "빈 상자", PNG), 409).get("data");
        assertThat(late.get("state").asText()).isEqualTo("SHIPPED");
        assertThat(late.get("shipDeadline").asText()).isNotBlank();
        assertThat(OffsetDateTime.parse(late.get("autoConfirmAt").asText())).isEqualTo(autoConfirmAt);
        assertThat(jdbc.queryForObject("select count(*) from web3_dispute_evidence where participation_id=?", Long.class, c.ticket)).isZero();
        data(action(c, "receipt-confirmation"), 200);

        code(autoConfirmation(c.auth, c.ticket), 403, "WEB3_403_01");
        var released = data(autoConfirmation(admin, c.ticket), 200);
        assertThat(released.get("state").asText()).isEqualTo("RELEASED");
        assertThat(chain.sent).hasSize(4);
        var done = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200);
        assertThat(done.get("state").asText()).isEqualTo("RELEASED");
        assertThat(done.get("nextActions")).isEmpty();
        assertThat(done.get("transactions").findValuesAsText("kind"))
                .containsExactly("CREATE", "DEPOSIT", "SHIP", "DELIVER", "AUTO_CONFIRM", "RELEASE");
        code(autoConfirmation(admin, c.ticket), 409, "WEB3_409_01");
    }

    @Test void dueOrdersAreReleasedOnceByTheGasOnlyKey() throws Exception {
        var c = prepare();
        String admin = admin();
        data(pay(c, UUID.randomUUID().toString()), 200);
        deposit(c);
        data(shipment(admin, c.ticket, UUID.randomUUID().toString()), 200);
        data(delivery(admin, c.ticket, UUID.randomUUID().toString()), 200);
        long order = orders.findByParticipationId(c.ticket).orElseThrow().getId();
        sync.sync(order);
        operations.releaseDue(0);
        assertThat(chain.sent).hasSize(3);

        chain.pass(EscrowAbi.CONFIRM_WINDOW_SECONDS + 60);
        operations.releaseDue(0);
        assertThat(chain.sent).hasSize(4);
        var transaction = chain.sent.getLast().decoded();
        assertThat(transaction.signedBy()).isEqualTo(SimulatedTransaction.TEST_AUTO_CONFIRM_KEY);
        assertThat(transaction.input()).startsWith(EscrowAbi.hash("releaseAfterConfirmWindow(bytes32)").substring(2, 10));
        assertThat(jdbc.queryForObject("select admin_id from web3_operator_records where participation_id=? and kind='AUTO_CONFIRM'",
                Long.class, c.ticket)).isZero();
        // 이벤트를 반영하기 전에도 체인 상태를 확인해 다시 보내지 않는다
        operations.releaseDue(0);
        sync.sync(order);
        operations.releaseDue(0);
        assertThat(chain.sent).hasSize(4);
        assertThat(orders.findById(order).orElseThrow().getState()).isEqualTo("RELEASED");
    }

    @Test void boardingPassAppearsAfterDepositAndItsMetadataIsPublicWithoutOrderSecrets() throws Exception {
        var c = prepare();
        String admin = admin();
        String tokenId = new BigInteger(EscrowAbi.orderId(c.ticket).substring(2), 16).toString();
        code(get("/api/v1/web3/passes/{token}", tokenId), 404, "WEB3_404_01");
        data(pay(c, UUID.randomUUID().toString()), 200);
        var created = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200);
        assertThat(created.get("boardingPass").isNull()).isTrue();
        code(get("/api/v1/web3/passes/{token}", tokenId), 404, "WEB3_404_01");

        deposit(c);
        var pass = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200).get("boardingPass");
        assertThat(pass.get("contractAddress").asText()).isEqualTo(PASS);
        assertThat(pass.get("tokenId").asText()).isEqualTo(tokenId);
        assertThat(pass.get("tokenUri").asText()).isEqualTo(PASS_BASE + tokenId);
        chain.passBaseUri = "";
        assertThat(data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200)
                .get("boardingPass").get("tokenUri").isNull()).isTrue();

        var response = mvc.perform(get("/api/v1/web3/passes/{token}", tokenId)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "public, max-age=60"))
                .andExpect(jsonPath("$.success").doesNotExist()).andExpect(jsonPath("$.data").doesNotExist())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        var metadata = json.readTree(response);
        assertThat(metadata.get("name").asText()).isEqualTo("조각보 탑승권 #" + c.ticket);
        assertThat(metadata.get("description").asText()).contains("다른 지갑으로 옮길 수 없어요");
        assertThat(metadata.get("attributes").findValuesAsText("trait_type")).containsExactly("상태", "공동제작", "탑승 번호");
        assertThat(metadata.get("attributes").get(0).get("value").asText()).isEqualTo("결제 보관 중");
        assertThat(metadata.get("attributes").get(1).get("value").asText()).isEqualTo("테스트 키링");
        assertThat(metadata.get("attributes").get(2).get("value").asLong()).isEqualTo(c.ticket);
        assertThat(metadata.get("image").asText()).startsWith("data:image/svg+xml;base64,");
        String svg = new String(java.util.Base64.getDecoder().decode(metadata.get("image").asText().substring(26)),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(svg).contains("테스트 키링", "결제 보관 중", "탑승 인원");
        var document = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new java.io.ByteArrayInputStream(svg.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThat(document.getDocumentElement().getTagName()).isEqualTo("svg");
        assertThat(response + svg).doesNotContain(c.buyer, c.artist, "11500000");

        jdbc.update("update projects set image_urls=" + jsonParameter() + " where id=?", "[\"/api/v1/files/pass-cover\"]", c.project);
        data(shipment(admin, c.ticket, UUID.randomUUID().toString()), 200);
        sync.sync(orders.findByParticipationId(c.ticket).orElseThrow().getId());
        var shipped = json.readTree(mvc.perform(get("/api/v1/web3/passes/{token}", tokenId)).andReturn()
                .getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(shipped.get("image").asText()).isEqualTo("http://localhost/api/v1/files/pass-cover");
        assertThat(shipped.get("attributes").get(0).get("value").asText()).isEqualTo("배송 중");
        data(delivery(admin, c.ticket, UUID.randomUUID().toString()), 200);
        sync.sync(orders.findByParticipationId(c.ticket).orElseThrow().getId());
        mvc.perform(get("/api/v1/web3/passes/{token}", tokenId)).andExpect(jsonPath("$.attributes[0].value").value("배송 도착"));
        jdbc.update("update projects set status='TAKEN_DOWN' where id=?", c.project);
        var hidden = json.readTree(mvc.perform(get("/api/v1/web3/passes/{token}", tokenId)).andReturn()
                .getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(hidden.get("attributes").findValuesAsText("trait_type")).containsExactly("상태", "탑승 번호");
        assertThat(hidden.get("image").asText()).startsWith("data:image/svg+xml;base64,");

        for (String invalid : new String[]{"abc", "-1", "0x10", BigInteger.ONE.shiftLeft(256).toString(), "1".repeat(79), "12345"}) {
            code(get("/api/v1/web3/passes/{token}", invalid), 404, "WEB3_404_01");
        }
    }

    @Test void paymentScreenDoesNotShowTheStoredZeroAsTheBalanceOfALinkedWallet() throws Exception {
        var c = prepare();
        data(withToken(get("/api/v1/web3/wallets/me"), c), 200);
        var linked = data(get("/api/v1/participations/{id}/payment", c.ticket).header("Authorization", c.auth), 200);
        assertThat(linked.get("method").get("type").asText()).isEqualTo("USDC");
        assertThat(linked.get("method").get("usdcBalance").isNull()).isTrue();
        // 서버가 잔액을 직접 갖고 있는 지갑(시연 데이터)은 그대로 보여 준다
        jdbc.update("update wallets set network='DEMO_TESTNET',balance_usdc=12.5 where member_id=?", c.fan.getId());
        var stored = data(get("/api/v1/participations/{id}/payment", c.ticket).header("Authorization", c.auth), 200);
        assertThat(new java.math.BigDecimal(stored.get("method").get("usdcBalance").asText())).isEqualByComparingTo("12.5");
    }

    @Test void adminsReadDisputeEvidenceAndNobodyElseDoes() throws Exception {
        var c = prepare();
        String admin = admin();
        assertThat(data(evidenceList(admin, c.ticket), 200)).isEmpty();
        data(pay(c, UUID.randomUUID().toString()), 200);
        deposit(c);
        data(shipment(admin, c.ticket, UUID.randomUUID().toString()), 200);
        var first = data(dispute(c, UUID.randomUUID().toString(), "빈 상자", PNG), 200);
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 4, 5};
        var second = data(multipart("/api/v1/web3/orders/{id}/disputes", c.ticket)
                .file(new MockMultipartFile("photos", "photo.png", "image/png", PNG))
                .file(new MockMultipartFile("photos", "photo.jpg", "image/jpeg", jpeg)).param("description", "찌그러진 상자")
                .header("Authorization", c.auth).header("X-Circle-User-Token", c.token)
                .header("Idempotency-Key", UUID.randomUUID().toString()), 200);
        var third = data(multipart("/api/v1/web3/orders/{id}/disputes", c.ticket).param("description", "사진 없음")
                .header("Authorization", c.auth).header("X-Circle-User-Token", c.token)
                .header("Idempotency-Key", UUID.randomUUID().toString()), 200);

        var rows = data(evidenceList(admin, c.ticket), 200);
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).get("evidenceId")).isEqualTo(first.get("evidenceId"));
        assertThat(rows.get(0).get("challengeId")).isEqualTo(first.get("challengeId"));
        assertThat(rows.get(0).get("memberId").asLong()).isEqualTo(c.fan.getId());
        assertThat(rows.get(0).get("description").asText()).isEqualTo("빈 상자");
        assertThat(rows.get(0).get("photoCount").asInt()).isEqualTo(1);
        assertThat(OffsetDateTime.parse(rows.get(0).get("createdAt").asText())).isBeforeOrEqualTo(OffsetDateTime.now());
        assertThat(rows.get(1).get("photoCount").asInt()).isEqualTo(2);
        assertThat(rows.get(2).get("evidenceId")).isEqualTo(third.get("evidenceId"));
        assertThat(rows.get(2).get("photoCount").asInt()).isZero();

        String firstId = first.get("evidenceId").asText(), secondId = second.get("evidenceId").asText();
        var image = mvc.perform(photo(admin, c.ticket, secondId, "1")).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn().getResponse();
        assertThat(image.getContentAsByteArray()).isEqualTo(jpeg);
        assertThat(mvc.perform(photo(admin, c.ticket, firstId, "0")).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andReturn().getResponse().getContentAsByteArray()).isEqualTo(PNG);

        code(photo(admin, c.ticket, firstId, "1"), 404, "WEB3_404_01");
        code(photo(admin, c.ticket, third.get("evidenceId").asText(), "0"), 404, "WEB3_404_01");
        code(photo(admin, c.ticket, "unknown", "0"), 404, "WEB3_404_01");
        code(photo(admin, c.ticket, firstId, "-1"), 400, "WEB3_400_01");
        code(photo(admin, c.ticket, firstId, "first"), 400, "WEB3_400_01");
        // 다른 뱃표 번호로는 같은 증빙을 열 수 없다
        var other = prepare();
        code(photo(admin, other.ticket, firstId, "0"), 404, "WEB3_404_01");
        assertThat(data(evidenceList(admin, other.ticket), 200)).isEmpty();
        code(evidenceList(admin, 99999999), 404, "WEB3_404_01");
        // 증빙을 올린 구매자 본인도 관리자 경로는 쓸 수 없다
        code(evidenceList(c.auth, c.ticket), 403, "WEB3_403_01");
        code(photo(c.auth, c.ticket, firstId, "0"), 403, "WEB3_403_01");
        code(get("/api/v1/web3/admin/orders/{id}/disputes", c.ticket), 401, "WEB3_401_01");
        mvc.perform(get("/api/v1/web3/admin/orders/{id}/disputes/{evidence}/photos/0", c.ticket, firstId))
                .andExpect(status().isUnauthorized());

        String stored = jdbc.queryForObject("select photo_keys from web3_dispute_evidence where evidence_id=?", String.class, firstId);
        java.nio.file.Files.delete(java.nio.file.Path.of("build/test-web3-files", stored));
        code(photo(admin, c.ticket, firstId, "0"), 404, "WEB3_404_01");
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.paths['/api/v1/web3/admin/orders/{participationId}/disputes'].get").exists())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.paths['/api/v1/web3/admin/orders/{participationId}/disputes/{evidenceId}/photos/{index}'].get.responses['200'].content['image/*']").exists());
    }

    @Test void changedShippingDateReachesOnlyOrdersThatAreNotOnChain() throws Exception {
        var c = prepare();
        data(pay(c, UUID.randomUUID().toString()), 200);
        // 같은 공동제작의 두 번째 뱃표: 서버에만 있고 아직 체인에 보내지 않은 주문
        var fan = saveMember(MemberType.FAN);
        long second = ticketWithPayment(c.project, fan, "JP", 2, "PAYMENT_PENDING", "WAITING");
        jdbc.update("update participations set payment_method_type='USDC' where id=?", second);
        jdbc.update("update payments set payment_method_type='USDC',total_amount_usdc=11.5,payment_deadline=? where participation_id=?",
                db(LocalDateTime.now().plusHours(1)), second);
        String buyer = address();
        wallet(fan.getId(), buyer);
        String token = "token-" + UUID.randomUUID();
        circle.wallets.put(token, new CircleStub.Wallet("wallet-" + UUID.randomUUID(), buyer, "20", "0.004"));
        orders.saveAndFlush(new EscrowOrder(second, c.project, buyer, c.artist, AMOUNT, endOfDay(c.shipping), 90,
                Web3EscrowIntegrationTest.CONTRACT, "0x036cbd53842c5426634e7929541ec2318f3dcf7e"));

        var moved = LocalDate.now().plusDays(60);
        assertThat(data(moveShipping(c.project, moved), 200).get("expectedShippingDate").asText()).isEqualTo(moved.toString());
        assertThat(orders.findByParticipationId(c.ticket).orElseThrow().getShipDeadline()).isEqualTo(endOfDay(c.shipping));
        assertThat(orders.findByParticipationId(second).orElseThrow().getShipDeadline()).isEqualTo(endOfDay(moved));
        var screen = data(get("/api/v1/participations/{id}/payment", second).header("Authorization", bearer(fan)), 200);
        assertThat(screen.get("shipDeadline").asText()).isEqualTo(moved + "T23:59:59+09:00");

        // 서명 직전에 발송 기한이 다시 바뀌면 옛 기한을 체인에 올리지 않는다
        var again = moved.plusDays(1);
        chain.beforeSigning = () -> jdbc.update("update web3_escrow_orders set ship_deadline=?,version=version+1 where participation_id=?",
                endOfDay(again), second);
        code(pay(bearer(fan), token, second, UUID.randomUUID().toString()), 409, "WEB3_409_01");
        assertThat(chain.sent).hasSize(1);
        assertThat(orders.findByParticipationId(second).orElseThrow().getCreateTxHash()).isNull();

        var paid = data(pay(bearer(fan), token, second, UUID.randomUUID().toString()), 200);
        assertThat(paid.get("shipDeadline").asText()).isEqualTo(again + "T23:59:59+09:00");
        assertThat(chain.sent).hasSize(2);
        assertThat(chain.sent.getLast().decoded().input()).endsWith("%064x".formatted(endOfDay(again)));
        // 이미 체인에 올라간 뱃표는 예치 전이어도 처음 기한 그대로다
        assertThat(data(pay(c, UUID.randomUUID().toString()), 200).get("shipDeadline").asText())
                .isEqualTo(c.shipping + "T23:59:59+09:00");
        assertThat(chain.sent).hasSize(2);
    }

    @Test void createdOrderWhoseShipDeadlinePassedCannotBeDeposited() throws Exception {
        var c = prepare();
        // 등록한 블록(기준+91초) 때는 기한 전이었고 지금은 지난 주문
        long passed = chain.base.getEpochSecond() + 100;
        jdbc.update("update payments set total_amount_usdc=11.5 where participation_id=?", c.ticket);
        orders.saveAndFlush(new EscrowOrder(c.ticket, c.project, c.buyer, c.artist, AMOUNT, passed, 90,
                Web3EscrowIntegrationTest.CONTRACT, "0x036cbd53842c5426634e7929541ec2318f3dcf7e"));
        event(c, "OrderCreated(bytes32,address,address,uint256,uint64)", 91, "%064x".formatted(AMOUNT) + "%064x".formatted(passed),
                c.buyer, c.artist);
        var state = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200);
        assertThat(state.get("state").asText()).isEqualTo("CREATED");
        assertThat(state.get("nextActions")).isEmpty();
        var refused = body(pay(c, UUID.randomUUID().toString()), 409);
        assertThat(refused.get("code").asText()).isEqualTo("WEB3_409_01");
        assertThat(refused.get("data").get("shipDeadline").asText()).endsWith("+09:00");
        assertThat(circle.signatures(c.token)).isEmpty();
        assertThat(chain.sent).isEmpty();
    }

    @Test void unconfirmedOperatorTransactionsAreNotSentAgain() throws Exception {
        var c = prepare();
        String key = UUID.randomUUID().toString();
        chain.holdTransactions = true;
        code(pay(c, key), 503, "WEB3_503_01");
        code(pay(c, key), 409, "WEB3_409_02");
        assertThat(chain.sent).hasSize(1);
        assertThat(circle.signatures(c.token)).isEmpty();

        var funded = prepare();
        chain.holdTransactions = false;
        data(pay(funded, UUID.randomUUID().toString()), 200);
        deposit(funded);
        String admin = admin();
        chain.holdTransactions = true;
        String shipmentKey = UUID.randomUUID().toString();
        code(shipment(admin, funded.ticket, shipmentKey), 503, "WEB3_503_01");
        code(shipment(admin, funded.ticket, shipmentKey), 409, "WEB3_409_02");
        assertThat(chain.sent).hasSize(3);
        assertThat(jdbc.queryForObject("select count(*) from web3_operator_records where participation_id=?", Long.class, funded.ticket))
                .isEqualTo(1);
    }

    @Test void malformedWeb3RequestsUseTheWeb3ErrorCode() throws Exception {
        var c = prepare();
        code(action(c, "disputes").contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"x\"}"), 400, "WEB3_400_01");
        code(post("/api/v1/web3/admin/orders/{id}/shipment", c.ticket).header("Authorization", admin())
                .header("Idempotency-Key", UUID.randomUUID().toString()).content("carrier=EMS"), 400, "WEB3_400_01");
        code(post("/api/v1/web3/wallets/email-otp").header("Authorization", c.auth).contentType(MediaType.TEXT_PLAIN)
                .content("x"), 400, "WEB3_400_01");
        assertThat(chain.sent).isEmpty();
    }

    @Test void refundNeedsThePassedDeadlineAndTheBuyerWallet() throws Exception {
        var c = prepare();
        long deadline = chain.base.plusSeconds(100).getEpochSecond();
        jdbc.update("update payments set total_amount_usdc=11.5 where participation_id=?", c.ticket);
        orders.saveAndFlush(new EscrowOrder(c.ticket, c.project, c.buyer, c.artist, AMOUNT, deadline, 90,
                Web3EscrowIntegrationTest.CONTRACT, "0x036cbd53842c5426634e7929541ec2318f3dcf7e"));
        code(action(c, "refund-request"), 404, "WEB3_404_01");
        event(c, "OrderCreated(bytes32,address,address,uint256,uint64)", 91, "%064x".formatted(AMOUNT) + "%064x".formatted(deadline),
                c.buyer, c.artist);
        event(c, "Deposited(bytes32,address,uint256)", 92, "%064x".formatted(AMOUNT), c.buyer);

        var stranger = prepare();
        code(action(stranger.auth, stranger.token, c.ticket, "refund-request"), 403, "WEB3_403_01");
        // 본인 뱃표여도 주문의 구매자 지갑이 아니면 챌린지를 만들지 않는다
        jdbc.update("delete from wallets where member_id=?", c.fan.getId());
        String wrong = "token-" + UUID.randomUUID();
        circle.wallets.put(wrong, new CircleStub.Wallet("wallet-wrong", address(), "1", "0"));
        code(action(c.auth, wrong, c.ticket, "refund-request"), 403, "WEB3_403_01");
        jdbc.update("delete from wallets where member_id=?", c.fan.getId());
        assertThat(data(action(c, "refund-request"), 200).get("challengeId").asText()).startsWith("challenge-");
        assertThat(circle.signatures(c.token)).containsExactly("claimRefund(bytes32)");
        var state = data(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 200);
        assertThat(state.get("pending").get("kind").asText()).isEqualTo("CLAIM_REFUND");
        assertThat(state.get("nextActions").toString()).isEqualTo("[\"CLAIM_REFUND\"]");
        code(shipment(admin(), c.ticket, UUID.randomUUID().toString()), 409, "WEB3_409_01");
        assertThat(chain.sent).isEmpty();
    }

    @Test void unregisteredAndMismatchedChainOrdersAreNotGuessed() throws Exception {
        var c = prepare();
        // 조각보에 등록하지 않은 주문이 같은 번호로 체인에 있으면(예: 시연 서버) 상태를 꾸며 내지 않는다
        String stray = address();
        event(c, "OrderCreated(bytes32,address,address,uint256,uint64)", 91, "%064x".formatted(AMOUNT) + "%064x".formatted(4_000_000_000L),
                c.buyer, stray);
        var conflict = body(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 409);
        assertThat(conflict.get("data").get("state").asText()).isEqualTo("CREATED");
        code(pay(c, UUID.randomUUID().toString()), 409, "WEB3_409_01");
        code(get("/api/v1/web3/orders/{id}/escrow", c.ticket).header("Authorization", c.auth), 409, "WEB3_409_01");
        assertThat(chain.sent).isEmpty();
        assertThat(circle.signatures(c.token)).isEmpty();

        var card = prepare();
        jdbc.update("update payments set payment_method_type='CARD' where participation_id=?", card.ticket);
        code(get("/api/v1/web3/orders/{id}/escrow", card.ticket).header("Authorization", card.auth), 404, "WEB3_404_01");
        var details = data(get("/api/v1/participations/{id}/payment", card.ticket).header("Authorization", card.auth), 200);
        assertThat(details.get("artistWalletAddress").isNull()).isTrue();
        assertThat(details.get("shipDeadline").isNull()).isTrue();

        // 체인에 아직 없는 오래된 등록 주문은 긴 과거 구간을 건너뛰어 바로 조회된다
        var old = prepare();
        orders.saveAndFlush(new EscrowOrder(old.ticket, old.project, old.buyer, old.artist, AMOUNT, 4_000_000_000L, 90,
                Web3EscrowIntegrationTest.CONTRACT, "0x036cbd53842c5426634e7929541ec2318f3dcf7e"));
        jdbc.update("update payments set total_amount_usdc=11.5 where participation_id=?", old.ticket);
        chain.tip = 50_000;
        var state = data(get("/api/v1/web3/orders/{id}/escrow", old.ticket).header("Authorization", old.auth), 200);
        assertThat(state.get("state").asText()).isEqualTo("NONE");
        assertThat(orders.findByParticipationId(old.ticket).orElseThrow().getNextBlock()).isEqualTo(49_999);
    }

    @Test void web3ServerOrderReachesPaidThroughTheInternalApis() throws Exception {
        var c = prepare();
        long artistMember = jdbc.queryForObject("select a.member_id from artists a join projects p on p.artist_id=a.id where p.id=?",
                Long.class, c.project);
        jdbc.update("delete from wallets where member_id=?", artistMember);
        code(terms(c.auth, c.ticket, SECRET), 409, "WEB3_409_01");
        data(report(c.auth, c.buyer, SECRET), 200);
        assertThat(body(terms(c.auth, c.ticket, SECRET), 409).get("data").get("reason").asText()).isEqualTo("ARTIST_WALLET_REQUIRED");
        data(report(bearer(accounts.findById(artistMember).orElseThrow()), c.artist, SECRET), 200);

        var issued = data(terms(c.auth, c.ticket, SECRET), 200);
        assertThat(issued.get("orderId").asText()).isEqualTo(EscrowAbi.orderId(c.ticket));
        assertThat(issued.get("buyer").asText()).isEqualTo(c.buyer);
        assertThat(issued.get("artist").asText()).isEqualTo(c.artist);
        assertThat(issued.get("amount").asText()).isEqualTo("11500000");
        assertThat(issued.get("shipDeadlineEpochSecond").asLong()).isEqualTo(endOfDay(c.shipping));
        assertThat(issued.get("shipDeadline").asText()).isEqualTo(c.shipping + "T23:59:59+09:00");
        assertThat(issued.get("chainState").asText()).isEqualTo("NONE");
        assertThat(data(terms(c.auth, c.ticket, SECRET), 200)).isEqualTo(issued);
        assertThat(chain.sent).isEmpty();
        assertThat(circle.signatures(c.token)).isEmpty();

        // Web3 서버가 받은 조건 그대로 createOrder 를 보내고 구매자가 예치한다
        event(c, "OrderCreated(bytes32,address,address,uint256,uint64)", chain.tip + 1,
                "%064x".formatted(AMOUNT) + "%064x".formatted(endOfDay(c.shipping)), c.buyer, c.artist);
        chain.tip += 3;
        var created = data(terms(c.auth, c.ticket, SECRET), 200);
        assertThat(created.get("chainState").asText()).isEqualTo("CREATED");
        deposit(c);
        code(terms(c.auth, c.ticket, SECRET), 409, "WEB3_409_01");
    }

    @Test void internalApisNeedTheSharedSecretAndTheMembersOwnToken() throws Exception {
        var c = prepare();
        String mine = address();
        for (String secret : new String[]{null, "", SECRET + "x"}) {
            code(report(c.auth, mine, secret), 403, "WEB3_403_01");
            code(terms(c.auth, c.ticket, secret), 403, "WEB3_403_01");
        }
        mvc.perform(report(null, mine, SECRET)).andExpect(status().isUnauthorized());
        mvc.perform(terms(null, c.ticket, SECRET)).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("select count(*) from wallets where member_id=?", Long.class, c.fan.getId())).isZero();

        code(report(c.auth, "0x123", SECRET), 400, "WEB3_400_01");
        code(internal("/internal/web3/wallets", c.auth, SECRET).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("address", mine, "blockchain", "ETH-SEPOLIA"))), 400, "WEB3_400_01");
        code(report(c.auth, c.artist, SECRET), 403, "WEB3_403_01");
        assertThat(data(report(c.auth, "0x" + mine.substring(2).toUpperCase(), SECRET), 200).get("address").asText()).isEqualTo(mine);
        data(report(c.auth, mine, SECRET), 200);
        code(report(c.auth, address(), SECRET), 409, "WEB3_409_01");

        var other = saveMember(MemberType.FAN);
        data(report(bearer(other), address(), SECRET), 200);
        code(terms(bearer(other), c.ticket, SECRET), 404, "WEB3_404_01");
        assertThat(orders.findByParticipationId(c.ticket)).isEmpty();
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/internal/web3/wallets']").doesNotExist());
        for (String unset : new String[]{"", "short"}) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> new Web3InternalAccess(unset).require(unset))
                    .isInstanceOf(com.jogakbo.domain.web3.exception.Web3Exception.class);
        }
    }

    @Test void issuedTermsStayFixedAndAreNeverGuessedAgainstTheChain() throws Exception {
        var c = prepare();
        data(report(c.auth, c.buyer, SECRET), 200);
        jdbc.update("update projects set expected_shipping_date=null where id=?", c.project);
        assertThat(body(terms(c.auth, c.ticket, SECRET), 409).get("data").get("reason").asText()).isEqualTo("SHIP_DEADLINE_REQUIRED");
        jdbc.update("update projects set expected_shipping_date=? where id=?", c.shipping, c.project);
        jdbc.update("update payments set payment_method_type='CARD' where participation_id=?", c.ticket);
        code(terms(c.auth, c.ticket, SECRET), 409, "WEB3_409_01");
        jdbc.update("update payments set payment_method_type='USDC' where participation_id=?", c.ticket);

        // 다른 서버가 다른 조건으로 만든 주문이 있으면 조건을 내주지 않고 행도 남기지 않는다
        var foreign = prepare();
        data(report(foreign.auth, foreign.buyer, SECRET), 200);
        event(foreign, "OrderCreated(bytes32,address,address,uint256,uint64)", chain.tip - 3,
                "%064x".formatted(AMOUNT) + "%064x".formatted(endOfDay(foreign.shipping)), foreign.buyer, address());
        assertThat(body(terms(foreign.auth, foreign.ticket, SECRET), 409).get("data").get("reason").asText())
                .isEqualTo("CHAIN_ORDER_MISMATCH");
        assertThat(orders.findByParticipationId(foreign.ticket)).isEmpty();

        var first = data(terms(c.auth, c.ticket, SECRET), 200);
        var moved = LocalDate.now().plusDays(60);
        data(moveShipping(c.project, moved), 200);
        assertThat(data(terms(c.auth, c.ticket, SECRET), 200)).isEqualTo(first);
        // 내준 지 오래됐는데 체인에 없으면 현재 예상 발송일로 다시 낸다
        jdbc.update("update web3_escrow_orders set create_submitted_at=?,version=version+1 where participation_id=?",
                db(LocalDateTime.now().minusMinutes(11)), c.ticket);
        assertThat(data(terms(c.auth, c.ticket, SECRET), 200).get("shipDeadline").asText()).isEqualTo(moved + "T23:59:59+09:00");

        jdbc.update("update web3_escrow_orders set ship_deadline=?,version=version+1 where participation_id=?",
                chain.base.getEpochSecond(), c.ticket);
        assertThat(body(terms(c.auth, c.ticket, SECRET), 409).get("data").get("shipDeadline").asText()).endsWith("+09:00");
    }

    private static MockHttpServletRequestBuilder internal(String path, String auth, String secret) {
        var request = post(path);
        if (auth != null) request.header("Authorization", auth);
        if (secret != null) request.header("X-Web3-Internal-Secret", secret);
        return request;
    }

    private MockHttpServletRequestBuilder report(String auth, String address, String secret) throws Exception {
        return internal("/internal/web3/wallets", auth, secret).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("address", address, "blockchain", "BASE-SEPOLIA")));
    }

    private static MockHttpServletRequestBuilder terms(String auth, long ticket, String secret) {
        return internal("/internal/web3/orders/" + ticket, auth, secret);
    }

    private void deposit(Case c) {
        event(c, "Deposited(bytes32,address,uint256)", chain.tip + 1, "%064x".formatted(AMOUNT), c.buyer);
        chain.tip += 3;
        sync.sync(orders.findByParticipationId(c.ticket).orElseThrow().getId());
        assertThat(paymentStatus(c)).isEqualTo("PAID");
    }

    private void event(Case c, String signature, long block, String data, String... addresses) {
        var topics = java.util.Arrays.stream(addresses).map(Web3EscrowIntegrationTest.Fixture::addressTopic).toArray(String[]::new);
        chain.append(EscrowAbi.orderId(c.ticket), signature, block,
                "0x" + "%064x".formatted(new BigInteger(UUID.randomUUID().toString().replace("-", ""), 16)), 0, data, topics);
    }

    private static Map<String, Object> activity(String hash, String operation, String type, String token, String amount, String state) {
        var row = new java.util.LinkedHashMap<String, Object>();
        row.put("txHash", hash);
        row.put("operation", operation);
        row.put("transactionType", type);
        row.put("state", state);
        row.put("createDate", "2026-11-26T05:00:00Z");
        if (token != null) row.put("tokenId", token);
        if (amount != null) row.put("amounts", List.of(amount));
        return row;
    }

    private static String address() {
        return "0x" + (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "").substring(0, 40);
    }

    private void wallet(long member, String address) {
        wallet(member, address, "BASE-SEPOLIA");
    }

    private void wallet(long member, String address, String network) {
        jdbc.update("insert into wallets(member_id,address,network,balance_usdc) values(?,?,?,0)", member, address, network);
    }

    private String paymentStatus(Case c) {
        return jdbc.queryForObject("select status from payments where participation_id=?", String.class, c.ticket);
    }

    private static MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request, Case c) {
        return request.header("Authorization", c.auth).header("X-Circle-User-Token", c.token);
    }

    private MockHttpServletRequestBuilder email(Case c, String email) throws Exception {
        return post("/api/v1/web3/wallets/email-otp").header("Authorization", c.auth).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "deviceId", "device-1")));
    }

    private static MockHttpServletRequestBuilder pay(Case c, String key) {
        return pay(c.auth, c.token, c.ticket, key);
    }

    private static MockHttpServletRequestBuilder pay(String auth, String token, long ticket, String key) {
        return post("/api/v1/web3/orders/{id}/payment-request", ticket).header("Authorization", auth)
                .header("X-Circle-User-Token", token).header("Idempotency-Key", key);
    }

    private static MockHttpServletRequestBuilder action(Case c, String path) {
        return action(c.auth, c.token, c.ticket, path);
    }

    private static MockHttpServletRequestBuilder action(String auth, String token, long ticket, String path) {
        return post("/api/v1/web3/orders/{id}/" + path, ticket).header("Authorization", auth)
                .header("X-Circle-User-Token", token).header("Idempotency-Key", UUID.randomUUID().toString());
    }

    private MockHttpServletRequestBuilder moveShipping(long project, LocalDate date) throws Exception {
        return patch("/api/v1/artists/me/projects/{id}/shipping-date", project).header("Authorization", owner(project))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("expectedShippingDate", date.toString(), "expectedVersion", version(project))));
    }

    private static long endOfDay(LocalDate date) {
        return date.atTime(23, 59, 59).atZone(ZoneId.of("Asia/Seoul")).toEpochSecond();
    }

    private static MockHttpServletRequestBuilder evidenceList(String auth, long ticket) {
        return get("/api/v1/web3/admin/orders/{id}/disputes", ticket).header("Authorization", auth);
    }

    private static MockHttpServletRequestBuilder photo(String auth, long ticket, String evidenceId, String index) {
        return get("/api/v1/web3/admin/orders/{id}/disputes/{evidence}/photos/{index}", ticket, evidenceId, index)
                .header("Authorization", auth);
    }

    private static MockHttpServletRequestBuilder dispute(Case c, String key, String description, byte[] photo) {
        return multipart("/api/v1/web3/orders/{id}/disputes", c.ticket)
                .file(new MockMultipartFile("photos", "photo.png", "image/png", photo)).param("description", description)
                .header("Authorization", c.auth).header("X-Circle-User-Token", c.token).header("Idempotency-Key", key);
    }

    private MockHttpServletRequestBuilder shipment(String auth, long ticket, String key) throws Exception {
        return post("/api/v1/web3/admin/orders/{id}/shipment", ticket).header("Authorization", auth).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                        Map.of("carrier", "EMS", "trackingNumber", "EE123456789KR", "pickedUpAt", "2026-11-30T10:00:00+09:00")));
    }

    private MockHttpServletRequestBuilder delivery(String auth, long ticket, String key) throws Exception {
        return delivery(auth, ticket, key, OffsetDateTime.now().minusHours(1));
    }

    private MockHttpServletRequestBuilder delivery(String auth, long ticket, String key, OffsetDateTime deliveredAt) throws Exception {
        return post("/api/v1/web3/admin/orders/{id}/delivery", ticket).header("Authorization", auth).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                        Map.of("carrier", "EMS", "trackingNumber", "EE123456789KR", "deliveredAt", deliveredAt.toString())));
    }

    private static MockHttpServletRequestBuilder autoConfirmation(String auth, long ticket) {
        return post("/api/v1/web3/admin/orders/{id}/auto-confirmation", ticket).header("Authorization", auth)
                .header("Idempotency-Key", UUID.randomUUID().toString());
    }

    private MockHttpServletRequestBuilder resolution(String auth, long ticket, boolean refund, String reason) throws Exception {
        return post("/api/v1/web3/admin/orders/{id}/resolution", ticket).header("Authorization", auth)
                .header("Idempotency-Key", UUID.randomUUID().toString()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("refundToBuyer", refund, "reason", reason)));
    }

    private JsonNode body(MockHttpServletRequestBuilder request, int expected) throws Exception {
        var response = mvc.perform(request).andReturn().getResponse();
        var content = response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(response.getStatus()).as(content).isEqualTo(expected);
        return json.readTree(content);
    }

    private JsonNode data(MockHttpServletRequestBuilder request, int expected) throws Exception {
        return body(request, expected).get("data");
    }

    private void code(MockHttpServletRequestBuilder request, int expected, String code) throws Exception {
        assertThat(body(request, expected).get("code").asText()).isEqualTo(code);
    }

    @TestConfiguration static class Circle {
        @Bean CircleStub circleStub() {
            return new CircleStub();
        }

        @Bean RestClientCustomizer circleApi(CircleStub stub) {
            return builder -> builder.requestInterceptor((request, body, execution) -> {
                if (!"api.circle.com".equals(request.getURI().getHost())) return execution.execute(request, body);
                var answer = stub.reply(request.getMethod().name(), request.getURI(), request.getHeaders(), body);
                var response = new MockClientHttpResponse(answer.body(), HttpStatusCode.valueOf(answer.status()));
                response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                return response;
            });
        }
    }
}
