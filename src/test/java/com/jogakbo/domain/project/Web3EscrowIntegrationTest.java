package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.web3.chain.EscrowAbi;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import com.jogakbo.domain.web3.service.EscrowSyncService;
import com.jogakbo.domain.settlement.service.SettlementCreator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.context.TestPropertySource;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Import(Web3EscrowIntegrationTest.Gateway.class)
@TestPropertySource(properties={"WEB3_SYNC_ENABLED=true","WEB3_RPC_URL=https://rpc.web3.test","WEB3_START_BLOCK=90",
        "app.exchange.krw-per-usd=1000","app.participation.scheduling-enabled=false","app.settlement.repair-enabled=false"})
class Web3EscrowIntegrationTest extends AppFeedbackTestSupport {
    static final String CONTRACT="0x82d2cef40268616df9affbdc9424b61a10e3678d";
    static final String BUYER="0x"+"1".repeat(40),ARTIST="0x"+"2".repeat(40);
    static final BigInteger AMOUNT=BigInteger.valueOf(11500000);
    @Autowired Fixture chain;
    @Autowired EscrowOrderRepository orders;
    @Autowired EscrowSyncService sync;
    @Autowired SettlementCreator settlements;
    @Autowired com.jogakbo.domain.web3.service.EscrowOrderRegistry registry;
    @Autowired com.jogakbo.domain.participation.repository.ParticipationRepository ticketRows;
    @Autowired com.jogakbo.domain.participation.repository.ParticipationPaymentRepository paymentRows;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    @BeforeEach void reset(){chain.reset();}

    record Case(long project,long ticket,long order,String fan,long deadline){}
    Case prepare(){
        long project=saveProject("PAYMENT",0);var fan=saveMember(MemberType.FAN);
        destination(project,"JP",1);
        long ticket=ticketWithPayment(project,fan,"JP",1,"PAYMENT_PENDING","WAITING");
        jdbc.update("update projects set current_quantity=1,goal_quantity=1,goal_amount=10000,payment_opened_at=?,payment_deadline=? where id=?",
                db(LocalDateTime.now().minusHours(1)),db(LocalDateTime.now().plusDays(1)),project);
        jdbc.update("update participations set payment_method_type='USDC' where id=?",ticket);
        jdbc.update("update payments set payment_method_type='USDC',total_amount_usdc=11.5,payment_deadline=? where participation_id=?",
                db(LocalDateTime.now().plusHours(1)),ticket);
        long deadline=chain.base.plusSeconds(100).getEpochSecond();
        var order=orders.saveAndFlush(new EscrowOrder(ticket,project,BUYER,ARTIST,AMOUNT,deadline,90,CONTRACT,
                "0x036cbd53842c5426634e7929541ec2318f3dcf7e"));
        return new Case(project,ticket,order.getId(),bearer(fan),deadline);
    }
    void events(Case c,String... kinds){
        var logs=new ArrayList<ObjectNode>();long block=91;
        for(String kind:kinds)logs.add(chain.event(c.ticket,c.deadline,kind,block++));
        chain.logs.put(EscrowAbi.orderId(c.ticket),logs);
    }
    String paymentStatus(Case c){return jdbc.queryForObject("select status from payments where participation_id=?",String.class,c.ticket);}
    long count(Case c){return jdbc.queryForObject("select count(*) from web3_escrow_events where order_id=?",Long.class,EscrowAbi.orderId(c.ticket));}

    @Test void confirmedDepositUpdatesPaymentAndTicketExactlyOnce() throws Exception {
        var c=prepare();events(c,"CREATED","DEPOSITED");
        mvc.perform(get("/api/v1/web3/orders/{id}/escrow",c.ticket).header("Authorization",c.fan))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.state").value("FUNDED"))
                .andExpect(jsonPath("$.data.amount").value("11500000"))
                // 탑승권이 없는 예전 계약을 읽는 동안에도 상태 조회는 그대로 된다
                .andExpect(jsonPath("$.data.boardingPass").isEmpty())
                .andExpect(jsonPath("$.data.deliveredAt").isEmpty());
        assertThat(paymentStatus(c)).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("select status from participations where id=?",String.class,c.ticket)).isEqualTo("DEPARTURE_PENDING");
        sync.sync(c.order);assertThat(count(c)).isEqualTo(2);
        mvc.perform(get("/api/v1/participations/{id}/payment",c.ticket).header("Authorization",c.fan))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.amounts.totalAmountUsd").value(11.5));
    }
    @Test void disputeRefundCompletesRefundAndRemovesTicketFromActiveWithoutCardRefund() throws Exception {
        var c=prepare();events(c,"CREATED","DEPOSITED","SHIPPED","DISPUTED","REFUNDED");
        sync.sync(c.order);sync.sync(c.order);
        assertThat(paymentStatus(c)).isEqualTo("REFUNDED");
        assertThat(jdbc.queryForObject("select completion_method from payment_refunds where participation_id=?",String.class,c.ticket)).isEqualTo("USDC_ESCROW");
        assertThat(jdbc.queryForObject("select count(*) from notifications where target_id=? and notification_type='REFUND_NOTICE'",Long.class,c.ticket)).isEqualTo(1);
        mvc.perform(get("/api/v1/participations/{id}/payment",c.ticket).header("Authorization",c.fan))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.refund.status").value("COMPLETED"));
    }
    @Test void releaseIsRecordedBeforeSettlementExistsAndFullUsdcAmountIsPaid() throws Exception {
        var c=prepare();events(c,"CREATED","DEPOSITED","SHIPPED","RELEASED");sync.sync(c.order);
        jdbc.update("update projects set status='SHIPPED' where id=?",c.project);
        jdbc.update("update project_countries set shipped_at=? where project_id=?",db(LocalDateTime.now()),c.project);
        settlements.repair(c.project);
        assertThat(jdbc.queryForObject("select usdc_payout_status from settlements where project_id=?",String.class,c.project)).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("select usdc_payout_amount from settlements where project_id=?",java.math.BigDecimal.class,c.project)).isEqualByComparingTo("11.5");
        assertThat(jdbc.queryForObject("select usdc_fee from settlements where project_id=?",Long.class,c.project)).isZero();
        long settlement=jdbc.queryForObject("select id from settlements where project_id=?",Long.class,c.project);
        mvc.perform(get("/api/v1/artists/me/settlements/{id}",settlement).header("Authorization",owner(c.project)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.bankAccount").isEmpty())
                .andExpect(jsonPath("$.data.card.paidAt").isEmpty())
                .andExpect(jsonPath("$.data.usdc.payoutAmountUsdc").value(11.5));
    }
    @Test void malformedAmountRollsBackWholeBatchAndRetryCanRecover() {
        var c=prepare();events(c,"CREATED","DEPOSITED");
        var deposit=chain.logs.get(EscrowAbi.orderId(c.ticket)).get(1);
        deposit.put("data","0x"+"%064x".formatted(AMOUNT.add(BigInteger.ONE)));
        assertThatThrownBy(()->sync.sync(c.order)).isInstanceOf(com.jogakbo.global.exception.CustomException.class);
        assertThat(paymentStatus(c)).isEqualTo("WAITING");assertThat(count(c)).isZero();
        assertThat(orders.findById(c.order).orElseThrow().getNextBlock()).isEqualTo(90);
        events(c,"CREATED","DEPOSITED");sync.sync(c.order);assertThat(paymentStatus(c)).isEqualTo("PAID");
    }
    @Test void rejectsWrongNetworkTokenAndCanonicalHashWithoutChanges(){
        var c=prepare();events(c,"CREATED","DEPOSITED");
        chain.chainId="0x1";assertThatThrownBy(()->sync.sync(c.order)).isInstanceOf(RuntimeException.class);
        chain.chainId="0x14a34";chain.wrongToken=true;assertThatThrownBy(()->sync.sync(c.order)).isInstanceOf(RuntimeException.class);
        chain.wrongToken=false;chain.reorg=true;assertThatThrownBy(()->sync.sync(c.order)).isInstanceOf(RuntimeException.class);
        assertThat(paymentStatus(c)).isEqualTo("WAITING");assertThat(count(c)).isZero();
    }
    @Test void deliveryAndAutoConfirmationAreAppliedBeforeTheReleaseSettlesTheOrder() throws Exception {
        var c=prepare();events(c,"CREATED","DEPOSITED","SHIPPED","DELIVERED");
        var logs=chain.logs.get(EscrowAbi.orderId(c.ticket));
        // 실제 계약처럼 AutoConfirmed 와 Released 는 한 거래의 연속된 로그다.
        var auto=chain.event(c.ticket,c.deadline,"AUTO_CONFIRMED",96);
        var released=chain.event(c.ticket,c.deadline,"RELEASED",96);released.put("logIndex","0x1");
        logs.add(auto);logs.add(released);
        sync.sync(c.order);sync.sync(c.order);
        assertThat(count(c)).isEqualTo(6);
        var order=orders.findById(c.order).orElseThrow();
        assertThat(order.getState()).isEqualTo("RELEASED");
        assertThat(order.getReleaseTxHash()).isEqualTo(released.get("transactionHash").asText());
        jdbc.update("update projects set status='SHIPPED' where id=?",c.project);
        jdbc.update("update project_countries set shipped_at=? where project_id=?",db(LocalDateTime.now()),c.project);
        settlements.repair(c.project);
        assertThat(jdbc.queryForObject("select usdc_payout_status from settlements where project_id=?",String.class,c.project)).isEqualTo("COMPLETED");
        var body=mvc.perform(get("/api/v1/web3/orders/{id}/escrow",c.ticket).header("Authorization",c.fan))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.state").value("RELEASED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(com.jayway.jsonpath.JsonPath.<List<String>>read(body,"$.data.transactions[*].kind"))
                .containsExactly("CREATE","DEPOSIT","SHIP","DELIVER","AUTO_CONFIRM","RELEASE");
    }

    @Test void deliveryBeforePickupOrWithAnotherConfirmWindowIsNotApplied(){
        var c=prepare();events(c,"CREATED","DEPOSITED","DELIVERED");
        assertThatThrownBy(()->sync.sync(c.order)).isInstanceOf(RuntimeException.class);
        assertThat(count(c)).isZero();
        events(c,"CREATED","DEPOSITED","SHIPPED","DELIVERED");
        chain.logs.get(EscrowAbi.orderId(c.ticket)).get(3)
                .put("data","0x"+"%064x".formatted(chain.blockTime(94)+EscrowAbi.CONFIRM_WINDOW_SECONDS+1));
        assertThatThrownBy(()->sync.sync(c.order)).isInstanceOf(RuntimeException.class);
        assertThat(count(c)).isZero();assertThat(paymentStatus(c)).isEqualTo("WAITING");
        events(c,"CREATED","DEPOSITED","SHIPPED","DELIVERED");sync.sync(c.order);
        assertThat(count(c)).isEqualTo(4);assertThat(orders.findById(c.order).orElseThrow().getState()).isEqualTo("SHIPPED");
    }

    @Test void authorizationAndMissingOrdersFailBeforeRpc() throws Exception {
        var c=prepare();
        mvc.perform(get("/api/v1/web3/orders/{id}/escrow",c.ticket)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("WEB3_401_01"));
        mvc.perform(get("/api/v1/web3/orders/{id}/escrow",c.ticket).header("Authorization",bearer(saveMember(MemberType.FAN))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/web3/orders/0/escrow").header("Authorization",c.fan)).andExpect(status().isBadRequest());
        assertThat(chain.calls.get()).isZero();
    }

    @Test void waitsForTwoBlocksBeforeApplyingDeposit(){
        var c=prepare();events(c,"CREATED","DEPOSITED");chain.tip=92;
        sync.sync(c.order);assertThat(paymentStatus(c)).isEqualTo("WAITING");assertThat(count(c)).isZero();
        chain.tip=94;sync.sync(c.order);assertThat(paymentStatus(c)).isEqualTo("PAID");assertThat(count(c)).isEqualTo(2);
    }

    @Test void lateDepositIsRecordedForReviewWithoutRestoringExpiredSeat(){
        var c=prepare();events(c,"CREATED","DEPOSITED");
        jdbc.update("update participations set status='EXPIRED',closure_reason='PAYMENT_EXPIRED',closed_at=? where id=?",db(LocalDateTime.now()),c.ticket);
        jdbc.update("update payments set status='EXPIRED' where participation_id=?",c.ticket);
        sync.sync(c.order);
        assertThat(paymentStatus(c)).isEqualTo("ACTION_REQUIRED");
        assertThat(jdbc.queryForObject("select last_failure_code from payments where participation_id=?",String.class,c.ticket)).isEqualTo("WEB3_DEPOSIT_REVIEW");
        assertThat(jdbc.queryForObject("select status from participations where id=?",String.class,c.ticket)).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("select payment_completed_at from projects where id=?",java.sql.Timestamp.class,c.project)).isNull();
    }

    @Test void escrowReleaseDoesNotCompleteCardPayoutOrDeductCardFeeFromUsdc(){
        var c=prepare();paidTicket(c.project,saveMember(MemberType.FAN),"JP",2,"DEPARTURE_PENDING");
        jdbc.update("update projects set current_quantity=2 where id=?",c.project);
        jdbc.update("update project_countries set quantity=2,participant_count=2 where project_id=?",c.project);
        events(c,"CREATED","DEPOSITED","SHIPPED","RELEASED");sync.sync(c.order);
        jdbc.update("update projects set status='SHIPPED' where id=?",c.project);
        jdbc.update("update project_countries set shipped_at=? where project_id=?",db(LocalDateTime.now()),c.project);
        settlements.repair(c.project);
        assertThat(jdbc.queryForObject("select status from settlements where project_id=?",String.class,c.project)).isEqualTo("WAITING");
        assertThat(jdbc.queryForObject("select card_fee from settlements where project_id=?",Long.class,c.project)).isEqualTo(1050);
        assertThat(jdbc.queryForObject("select card_paid_at from settlements where project_id=?",java.sql.Timestamp.class,c.project)).isNull();
        assertThat(jdbc.queryForObject("select usdc_fee from settlements where project_id=?",Long.class,c.project)).isZero();
        assertThat(jdbc.queryForObject("select usdc_payout_amount from settlements where project_id=?",java.math.BigDecimal.class,c.project)).isEqualByComparingTo("11.5");
    }

    @Test void concurrentSynchronizersApplyOnePersistedEventSequence() throws Exception {
        var c=prepare();events(c,"CREATED","DEPOSITED");
        var start=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.Callable<Void> run=()->{start.await();sync.sync(c.order);return null;};
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first=pool.submit(run);var second=pool.submit(run);start.countDown();
            first.get(20,java.util.concurrent.TimeUnit.SECONDS);second.get(20,java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(count(c)).isEqualTo(2);assertThat(paymentStatus(c)).isEqualTo("PAID");
        assertThat(orders.findById(c.order).orElseThrow().getNextBlock()).isEqualTo(101);
    }

    @Test void serverSnapshotUsesDatabaseWalletsDeadlineAndImmutableQuote(){
        var c=prepare();orders.deleteById(c.order);
        long fan=jdbc.queryForObject("select member_id from participations where id=?",Long.class,c.ticket);
        long artist=jdbc.queryForObject("select a.member_id from artists a join projects p on p.artist_id=a.id where p.id=?",Long.class,c.project);
        jdbc.update("insert into wallets(member_id,address,network,balance_usdc) values(?,?,'BASE-SEPOLIA',0)",fan,BUYER);
        jdbc.update("insert into wallets(member_id,address,network,balance_usdc) values(?,?,'BASE-SEPOLIA',0)",artist,ARTIST);
        var shipping=java.time.LocalDate.now().plusDays(30);
        jdbc.update("update projects set expected_shipping_date=? where id=?",shipping,c.project);
        jdbc.update("update payments set total_amount_usdc=null where participation_id=?",c.ticket);
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status->{var ticket=ticketRows.findByIdAndMemberId(c.ticket,fan).orElseThrow();registry.open(ticket,paymentRows.findByParticipationId(c.ticket).orElseThrow());});
        var snapshot=orders.findByParticipationId(c.ticket).orElseThrow();
        assertThat(snapshot.getBuyer()).isEqualTo(BUYER);assertThat(snapshot.getArtist()).isEqualTo(ARTIST);
        assertThat(snapshot.amount()).isEqualTo(AMOUNT);
        assertThat(snapshot.getShipDeadline()).isEqualTo(shipping.atTime(23,59,59).atZone(java.time.ZoneId.of("Asia/Seoul")).toEpochSecond());
        tx.executeWithoutResult(status->{var payment=paymentRows.findByParticipationId(c.ticket).orElseThrow();payment.snapshotUsdc(new java.math.BigDecimal("99"));});
        assertThat(paymentRows.findByParticipationId(c.ticket).orElseThrow().getTotalAmountUsdc()).isEqualByComparingTo("11.5");
    }

    @Test void refundAfterSettlementCreationClearsUsdcForecastWithoutPretendingPayout(){
        var c=prepare();events(c,"CREATED","DEPOSITED","SHIPPED","DISPUTED","REFUNDED");chain.tip=95;
        sync.sync(c.order);jdbc.update("update projects set status='SHIPPED' where id=?",c.project);
        jdbc.update("update project_countries set shipped_at=? where project_id=?",db(LocalDateTime.now()),c.project);
        settlements.repair(c.project);chain.tip=107;sync.sync(c.order);
        assertThat(paymentStatus(c)).isEqualTo("REFUNDED");
        assertThat(jdbc.queryForObject("select usdc_payout_status from settlements where project_id=?",String.class,c.project)).isEqualTo("REFUNDED");
        assertThat(jdbc.queryForObject("select usdc_payout_amount from settlements where project_id=?",java.math.BigDecimal.class,c.project)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("select usdc_paid_at from settlements where project_id=?",java.sql.Timestamp.class,c.project)).isNull();
    }

    @Test void wrongBuyerOrOrderNeverChangesPayment(){
        var c=prepare();events(c,"CREATED","DEPOSITED");
        var log=chain.logs.get(EscrowAbi.orderId(c.ticket)).get(1);
        ((com.fasterxml.jackson.databind.node.ArrayNode)log.get("topics")).set(2,json.getNodeFactory().textNode("0x"+"0".repeat(24)+ARTIST.substring(2)));
        assertThatThrownBy(()->sync.sync(c.order)).isInstanceOf(RuntimeException.class);
        assertThat(count(c)).isZero();assertThat(paymentStatus(c)).isEqualTo("WAITING");
        events(c,"CREATED","DEPOSITED");
        ((com.fasterxml.jackson.databind.node.ArrayNode)chain.logs.get(EscrowAbi.orderId(c.ticket)).get(1).get("topics"))
                .set(1,json.getNodeFactory().textNode(EscrowAbi.orderId(c.ticket+999)));
        assertThatThrownBy(()->sync.sync(c.order)).isInstanceOf(RuntimeException.class);
        assertThat(count(c)).isZero();assertThat(paymentStatus(c)).isEqualTo("WAITING");
    }

    @Test void alreadyAppliedCheckpointIsVerifiedAgainstCanonicalChain(){
        var c=prepare();events(c,"CREATED","DEPOSITED");sync.sync(c.order);chain.reorg=true;
        assertThatThrownBy(()->sync.sync(c.order)).isInstanceOf(RuntimeException.class);
        assertThat(count(c)).isEqualTo(2);assertThat(paymentStatus(c)).isEqualTo("PAID");
        assertThat(orders.findById(c.order).orElseThrow().getNextBlock()).isEqualTo(101);
    }

    @Test void backlogDoesNotAdvertiseAnOldStateAsCurrent() throws Exception {
        var c=prepare();events(c,"CREATED","DEPOSITED");chain.tip=5000;
        mvc.perform(get("/api/v1/web3/orders/{id}/escrow",c.ticket).header("Authorization",c.fan))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("WEB3_503_01"));
        assertThat(orders.findById(c.order).orElseThrow().getNextBlock()).isEqualTo(2090);
        assertThat(count(c)).isEqualTo(2);
    }

    @Test void directRefundRequiresShippingDeadlineAndCompletesWithoutDispute(){
        var c=prepare();events(c,"CREATED","DEPOSITED","REFUNDED");
        assertThatThrownBy(()->sync.sync(c.order)).isInstanceOf(RuntimeException.class);
        assertThat(count(c)).isZero();
        var logs=chain.logs.get(EscrowAbi.orderId(c.ticket));logs.set(2,chain.event(c.ticket,c.deadline,"REFUNDED",101));
        chain.tip=103;sync.sync(c.order);
        assertThat(paymentStatus(c)).isEqualTo("REFUNDED");assertThat(count(c)).isEqualTo(3);
    }

    @Test void missingWalletsNeverBindAnOrderToDemoAddresses(){
        var c=prepare();orders.deleteById(c.order);
        long fan=jdbc.queryForObject("select member_id from participations where id=?",Long.class,c.ticket);
        var tx=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status->registry.open(ticketRows.findByIdAndMemberId(c.ticket,fan).orElseThrow(),paymentRows.findByParticipationId(c.ticket).orElseThrow()));
        assertThat(orders.findByParticipationId(c.ticket)).isEmpty();
    }

    @TestConfiguration static class Gateway {
        @Bean Fixture chainFixture(){return new Fixture();}
        @Bean RestClientCustomizer chainRpc(Fixture fixture){return builder->builder.requestInterceptor((request,body,execution)->{
            if(!"rpc.web3.test".equals(request.getURI().getHost())) return execution.execute(request,body);
            var response=new MockClientHttpResponse(fixture.reply(body),HttpStatus.OK);
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);return response;
        });}
    }
    static class Fixture {
        final ObjectMapper mapper=new ObjectMapper();
        final Map<String,List<ObjectNode>> logs=new ConcurrentHashMap<>();
        final AtomicInteger calls=new AtomicInteger();
        final Instant base=Instant.now().minusSeconds(120);
        volatile String chainId="0x14a34";
        volatile boolean wrongToken,reorg,rejectCalls,holdTransactions;
        /** 운영 지갑이 서명하기 직전(가스 추정)에 끼어드는 변경을 흉내 낸다. */
        volatile Runnable beforeSigning;
        volatile long tip=102;
        /** 운영 지갑이 보낸 거래(테스트가 서명과 내용을 확인한다). */
        final List<SentTransaction> sent=new java.util.concurrent.CopyOnWriteArrayList<>();
        final Map<String,Long> receipts=new ConcurrentHashMap<>();
        void reset(){logs.clear();calls.set(0);sent.clear();receipts.clear();chainId="0x14a34";wrongToken=false;reorg=false;rejectCalls=false;holdTransactions=false;beforeSigning=null;tip=102;jumpBlock=Long.MAX_VALUE;jumpSeconds=0;passContract=null;passBaseUri="";}
        record SentTransaction(String hash,SimulatedTransaction decoded){}
        /** 탑승권 계약 주소. null 이면 boardingPass() 가 없는 예전 계약처럼 답한다. */
        volatile String passContract,passBaseUri="";
        static String stringResult(String value){
            byte[] bytes=value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            String hex=java.util.HexFormat.of().formatHex(bytes);
            return "0x"+"%064x".formatted(32)+"%064x".formatted(bytes.length)+hex+"0".repeat((64-hex.length()%64)%64);
        }
        static String hash(long block){return "0x"+"%064x".formatted(block);}
        ObjectNode event(long ticket,long deadline,String kind,long block){
            String signature=switch(kind){
                case "CREATED"->"OrderCreated(bytes32,address,address,uint256,uint64)";
                case "DEPOSITED"->"Deposited(bytes32,address,uint256)";
                case "SHIPPED"->"ShipmentConfirmed(bytes32)";
                case "DELIVERED"->"DeliveryConfirmed(bytes32,uint64)";
                case "AUTO_CONFIRMED"->"AutoConfirmed(bytes32)";
                case "DISPUTED"->"DisputeOpened(bytes32,address)";
                case "REFUNDED"->"Refunded(bytes32,address,uint256)";
                default->"Released(bytes32,address,uint256)";
            };
            var log=mapper.createObjectNode();var topics=log.putArray("topics").add(EscrowAbi.hash(signature)).add(EscrowAbi.orderId(ticket));
            if(!List.of("SHIPPED","DELIVERED","AUTO_CONFIRMED").contains(kind))
                topics.add("0x"+"0".repeat(24)+(kind.equals("RELEASED")?ARTIST:BUYER).substring(2));
            if(kind.equals("CREATED"))topics.add("0x"+"0".repeat(24)+ARTIST.substring(2));
            String data=List.of("SHIPPED","DISPUTED","AUTO_CONFIRMED").contains(kind)?""
                    :kind.equals("DELIVERED")?"%064x".formatted(blockTime(block)+EscrowAbi.CONFIRM_WINDOW_SECONDS):"%064x".formatted(AMOUNT);
            if(kind.equals("CREATED"))data+="%064x".formatted(deadline);
            log.put("data","0x"+data);log.put("removed",false);log.put("address",CONTRACT);
            log.put("blockNumber","0x"+Long.toHexString(block));log.put("blockHash",hash(block));
            log.put("transactionHash",hash(block+10000+ticket*100));log.put("logIndex","0x0");return log;
        }
        /** 이 블록부터 블록 시각을 건너뛴다(구매확정 기간이 지난 상황). */
        volatile long jumpBlock=Long.MAX_VALUE,jumpSeconds;
        void pass(long seconds){jumpSeconds+=seconds;jumpBlock=tip+1;tip+=3;}
        long blockTime(long block){return base.plusSeconds(block).getEpochSecond()+(block>=jumpBlock?jumpSeconds:0);}
        /** 해당 블록까지의 이벤트로 새 계약의 getOrder 응답(6워드: 구매자 · 작가 · 금액 · 발송 기한 · 도착 시각 · 상태)을 만든다. */
        String order(String orderId,long block){
            String[] words={"0".repeat(64),"0".repeat(64),"0".repeat(64),"0".repeat(64),"0".repeat(64)};int state=0;
            for(var log:logs.getOrDefault(orderId,List.of())){
                if(Long.parseLong(log.path("blockNumber").asText().substring(2),16)>block)continue;
                String topic=log.path("topics").get(0).asText();
                if(topic.equals(EscrowAbi.hash("OrderCreated(bytes32,address,address,uint256,uint64)"))){
                    words=new String[]{log.path("topics").get(2).asText().substring(2),log.path("topics").get(3).asText().substring(2),
                            log.path("data").asText().substring(2,66),log.path("data").asText().substring(66),"0".repeat(64)};state=1;
                } else if(topic.equals(EscrowAbi.hash("Deposited(bytes32,address,uint256)")))state=2;
                else if(topic.equals(EscrowAbi.hash("ShipmentConfirmed(bytes32)")))state=3;
                else if(topic.equals(EscrowAbi.hash("DisputeOpened(bytes32,address)")))state=4;
                else if(topic.equals(EscrowAbi.hash("DeliveryConfirmed(bytes32,uint64)")))
                    words[4]="%064x".formatted(blockTime(Long.parseLong(log.path("blockNumber").asText().substring(2),16)));
                else if(topic.equals(EscrowAbi.hash("AutoConfirmed(bytes32)")))continue;
                else if(topic.equals(EscrowAbi.hash("Released(bytes32,address,uint256)")))state=5;
                else state=6;
            }
            return "0x"+String.join("",words)+"%064x".formatted(state);
        }
        static String addressTopic(String address){return "0x"+"0".repeat(24)+address.substring(2);}
        void append(String orderId,String signature,long block,String hash,int index,String data,String... topics){
            var log=mapper.createObjectNode();var list=log.putArray("topics").add(EscrowAbi.hash(signature)).add(orderId);
            for(String topic:topics)list.add(topic);
            log.put("data","0x"+data);log.put("removed",false);log.put("address",CONTRACT);
            log.put("blockNumber","0x"+Long.toHexString(block));log.put("blockHash",hash(block));
            log.put("transactionHash",hash);log.put("logIndex","0x"+Integer.toHexString(index));
            logs.computeIfAbsent(orderId,key->new java.util.concurrent.CopyOnWriteArrayList<>()).add(log);
        }
        private synchronized String execute(String raw){
            var transaction=SimulatedTransaction.decode(raw);
            if(holdTransactions){sent.add(new SentTransaction(transaction.hash(),transaction));return transaction.hash();}
            String hash=transaction.hash(),input=transaction.input(),orderId="0x"+input.substring(8,72);
            long block=tip+1;String current=order(orderId,tip);int state=Integer.parseInt(current.substring(current.length()-1));
            if(input.startsWith(selector("createOrder(bytes32,address,address,uint256,uint64)"))){
                if(state!=0)throw new IllegalStateException("exists");
                append(orderId,"OrderCreated(bytes32,address,address,uint256,uint64)",block,hash,0,input.substring(200,328),
                        "0x"+input.substring(72,136),"0x"+input.substring(136,200));
            } else if(input.startsWith(selector("confirmShipment(bytes32)"))){
                if(state!=2)throw new IllegalStateException("state");
                append(orderId,"ShipmentConfirmed(bytes32)",block,hash,0,"");
            } else if(input.startsWith(selector("confirmDelivery(bytes32)"))){
                if(state!=3||delivered(current)!=0)throw new IllegalStateException("state");
                append(orderId,"DeliveryConfirmed(bytes32,uint64)",block,hash,0,"%064x".formatted(blockTime(block)+EscrowAbi.CONFIRM_WINDOW_SECONDS));
            } else if(input.startsWith(selector("releaseAfterConfirmWindow(bytes32)"))){
                if(state!=3||delivered(current)==0||blockTime(tip)<=delivered(current)+EscrowAbi.CONFIRM_WINDOW_SECONDS)
                    throw new IllegalStateException("window");
                append(orderId,"AutoConfirmed(bytes32)",block,hash,0,"");
                append(orderId,"Released(bytes32,address,uint256)",block,hash,1,current.substring(130,194),"0x"+current.substring(66,130));
            } else if(input.startsWith(selector("resolveDispute(bytes32,bool,string)"))){
                if(state!=4)throw new IllegalStateException("state");
                boolean refund=input.charAt(135)=='1';
                append(orderId,refund?"Refunded(bytes32,address,uint256)":"Released(bytes32,address,uint256)",block,hash,1,
                        current.substring(130,194),"0x"+current.substring(refund?2:66,refund?66:130));
            } else throw new IllegalStateException("unknown call");
            tip=block+2;receipts.put(hash,block);sent.add(new SentTransaction(hash,transaction));return hash;
        }
        static String selector(String signature){return EscrowAbi.hash(signature).substring(2,10);}
        private static long delivered(String order){return Long.parseLong(order.substring(258,322),16);}
        byte[] reply(byte[] body) throws java.io.IOException {
            calls.incrementAndGet();JsonNode request=mapper.readTree(body);JsonNode params=request.path("params");
            if(rejectCalls&&request.path("method").asText().equals("eth_estimateGas"))
                return mapper.writeValueAsBytes(Map.of("jsonrpc","2.0","id",request.path("id").asLong(),"error",Map.of("code",3,"message","execution reverted")));
            if(beforeSigning!=null&&request.path("method").asText().equals("eth_estimateGas")){var action=beforeSigning;beforeSigning=null;action.run();}
            Object result=switch(request.path("method").asText()){
                case "eth_chainId"->chainId;
                case "eth_blockNumber"->"0x"+Long.toHexString(tip);
                case "eth_call"->{String data=params.get(0).path("data").asText();
                    if(data.equals("0x"+selector("boardingPass()"))){
                        if(passContract==null)throw new IllegalStateException("no boarding pass");
                        yield addressTopic(passContract);}
                    if(data.startsWith("0x"+selector("tokenURI(uint256)")))
                        yield stringResult(passBaseUri.isEmpty()?"":passBaseUri+new BigInteger(data.substring(10),16));
                    if(data.startsWith("0x"+selector("getOrder(bytes32)"))){String tag=params.get(1).asText();
                        yield order("0x"+data.substring(10),tag.equals("latest")?tip:Long.parseLong(tag.substring(2),16));}
                    yield "0x"+"0".repeat(24)+(wrongToken?BUYER.substring(2):"036cbd53842c5426634e7929541ec2318f3dcf7e");}
                case "eth_getTransactionCount"->"0x"+Integer.toHexString(sent.size());
                case "eth_gasPrice"->"0x3b9aca00";
                case "eth_estimateGas"->"0x30d40";
                case "eth_sendRawTransaction"->execute(params.get(0).asText());
                case "eth_getTransactionReceipt"->{Long block=receipts.get(params.get(0).asText());
                    yield block==null?null:Map.of("status","0x1","blockNumber","0x"+Long.toHexString(block));}
                case "eth_getBlockByNumber"->{long n=Long.parseLong(params.get(0).asText().substring(2),16);yield Map.of("number",params.get(0).asText(),"hash",reorg?hash(n+100):hash(n),"timestamp","0x"+Long.toHexString(blockTime(n)));}
                case "eth_getLogs"->{var filter=params.get(0);long from=Long.parseLong(filter.path("fromBlock").asText().substring(2),16),to=Long.parseLong(filter.path("toBlock").asText().substring(2),16);
                    yield logs.getOrDefault(filter.path("topics").get(1).asText(),List.of()).stream().filter(log->{long n=Long.parseLong(log.path("blockNumber").asText().substring(2),16);return n>=from&&n<=to;}).toList();}
                default->throw new IllegalArgumentException("Unexpected RPC method");
            };
            var answer=new LinkedHashMap<String,Object>();answer.put("jsonrpc","2.0");answer.put("id",request.path("id").asLong());answer.put("result",result);
            return mapper.writeValueAsBytes(answer);
        }
    }
}
