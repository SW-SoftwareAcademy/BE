package com.jogakbo.domain.project;
import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.settlement.service.SettlementCreator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@TestPropertySource(properties={"app.payout-account.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:settlement_features;MODE=MySQL;DB_CLOSE_DELAY=-1}"})
class AdminSettlementIntegrationTest extends ReportTestSupport {
    @Autowired SettlementCreator creator;
    long settlement(){
        long p=saveProject("SHIPPED",0);destination(p,"JP",1);paidTicket(p,saveMember(MemberType.FAN),"JP",1,"SHIPPED");
        jdbc.update("update project_countries set shipped_at=? where project_id=?",LocalDateTime.now().minusDays(3),p);creator.repair(p);
        return jdbc.queryForObject("select id from settlements where project_id=?",Long.class,p);
    }
    @Test void releaseHoldPreservesMoneyAndAuditAndIsIdempotent()throws Exception{
        String admin=admin();long s=settlement();
        long amount=jdbc.queryForObject("select card_net from settlements where id=?",Long.class,s);
        call(admin,s,"hold","hold-for-release",Map.of("reason","검토","expectedVersion",0),200);
        mvc.perform(get("/api/v1/admin/settlements/"+s).header("Authorization",admin)).andExpect(jsonPath("$.data.allowedActions",org.hamcrest.Matchers.hasItem("RELEASE_HOLD")));
        var request=Map.of("reason","확인 완료","expectedVersion",1);
        var result=call(admin,s,"hold-release","release",request,200);
        assertThat(result.path("status").asText()).isEqualTo("WAITING");
        assertThat(call(admin,s,"hold-release","release",request,200)).isEqualTo(result);
        call(admin,s,"hold-release","release",Map.of("reason","다른사유","expectedVersion",1),409);
        call(admin,s,"hold-release","release-new",Map.of("reason","다시","expectedVersion",2),409);
        call(bearer(saveMember(MemberType.FAN)),s,"hold-release","unauthorized",request,403);
        assertThat(jdbc.queryForObject("select card_net from settlements where id=?",Long.class,s)).isEqualTo(amount);
        assertThat(jdbc.queryForObject("select card_paid_at from settlements where id=?",LocalDateTime.class,s)).isNull();
        assertThat(jdbc.queryForObject("select count(*) from operation_audit_logs where target_id=? and action_type='SETTLEMENT_HOLD_RELEASED'",Long.class,s)).isEqualTo(1);
    }
    void account(long s)throws Exception{
        long p=jdbc.queryForObject("select project_id from settlements where id=?",Long.class,s);
        mvc.perform(put(PayoutAccountIntegrationTest.URL).header("Authorization",owner(p)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("bankName","은행","accountNumber","000000001234","holderName","예금주","expectedVersion",0)))).andExpect(status().isOk());
    }
    String url(long s,String action){return "/api/v1/admin/settlements/"+s+"/"+action;}
    JsonNode call(String admin,long s,String action,String key,Object body,int code)throws Exception{
        var request=post(url(s,action)).header("Authorization",admin).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if(key!=null)request.header("Idempotency-Key",key);
        return data(mvc.perform(request).andExpect(status().is(code)).andReturn());
    }
    @Test void holdCompleteSnapshotReplayAndQueue()throws Exception{
        String admin=admin();long s=settlement();account(s);
        mvc.perform(get("/api/v1/admin/settlements/"+s).header("Authorization",admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ledgerReconciled").isEmpty()).andExpect(jsonPath("$.data.bankAccount.accountNumberMasked").value("****1234"))
                .andExpect(jsonPath("$.data.payoutAccount.accountAccessRequired").value(true));
        call(admin,s,"hold","hold",Map.of("reason","확인중","expectedVersion",0),200);
        mvc.perform(get("/api/v1/admin/settlements/"+s).header("Authorization",admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hold.heldBy").isNumber()).andExpect(jsonPath("$.data.hold.heldByName").isNotEmpty())
                .andExpect(jsonPath("$.data.accountRegisteredAt").isNotEmpty())
                .andExpect(jsonPath("$.data.bankAccount.holderNameVerified").value(false));
        mvc.perform(get("/api/v1/admin/settlements").header("Authorization",admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.counts.ON_HOLD").isNumber());
        call(admin,s,"hold","hold2",Map.of("reason","확인중","expectedVersion",1),409);
        var body=Map.of("bankTransferConfirmed",true,"expectedVersion",1);
        var done=call(admin,s,"bank-payout-confirmation","paid",body,200);
        assertThat(done.get("bankPayoutAmount").asLong()).isEqualTo(9450);
        String notice=jdbc.queryForObject("select body from notifications where target_type='SETTLEMENT' and target_id=? order by id desc limit 1",String.class,s);
        assertThat(notice).contains("#"+s,"9,450 KRW").doesNotContain("예금주","1234");
        assertThat(jdbc.queryForObject("select body from operation_emails where purpose='SETTLEMENT_COMPLETED' and source_id=?",String.class,s)).isEqualTo(notice);
        assertThat(call(admin,s,"bank-payout-confirmation","paid",body,200).get("auditLogId")).isEqualTo(done.get("auditLogId"));
        call(admin,s,"bank-payout-confirmation","other",body,409);
        call(admin,s,"bank-payout-confirmation","paid",Map.of("bankTransferConfirmed",true,"expectedVersion",0),409);
        long p=jdbc.queryForObject("select project_id from settlements where id=?",Long.class,s);
        mvc.perform(put(PayoutAccountIntegrationTest.URL).header("Authorization",owner(p)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("bankName","새은행","accountNumber","111111115678","holderName","새이름","expectedVersion",1)))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/settlements/"+s).header("Authorization",admin))
                .andExpect(jsonPath("$.data.bankAccount.accountNumberMasked").value("****1234"))
                .andExpect(jsonPath("$.data.bankAccount.holderNameVerified").doesNotExist())
                .andExpect(jsonPath("$.data.bankAccount.registeredAt").doesNotExist());
        assertThat(jdbc.queryForObject("select count(*) from operation_emails where purpose like 'SETTLEMENT_%' and source_id=?",Long.class,s)).isEqualTo(2);
    }
    @Test void missingAccountAndFuturePaidAtRejectAndRequestCooldown()throws Exception{
        String admin=admin();long s=settlement();
        call(admin,s,"bank-payout-confirmation",null,Map.of("bankTransferConfirmed",true,"expectedVersion",0),400);
        call(admin,s,"bank-payout-confirmation","missing",Map.of("bankTransferConfirmed",true,"expectedVersion",0),409);
        call(admin,s,"payout-account-request","request",Map.of("expectedVersion",0),201);
        call(admin,s,"payout-account-request","request",Map.of("expectedVersion",0),201);
        var cooldown=call(admin,s,"payout-account-request","request2",Map.of("expectedVersion",1),429);
        assertThat(cooldown.path("reason").asText()).isEqualTo("COOLDOWN");
        assertThat(cooldown.path("nextAvailableAt").asText()).isNotBlank();
        call(admin,s,"payout-account-request","stale",Map.of("expectedVersion",0),409);
        mvc.perform(get("/api/v1/admin/settlements/"+s).header("Authorization",admin))
                .andExpect(jsonPath("$.data.nextAccountRequestAvailableAt").isNotEmpty())
                .andExpect(jsonPath("$.data.allowedActions",org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("REQUEST_PAYOUT_ACCOUNT"))));
        jdbc.update("update settlements set account_requested_at=? where id=?",LocalDateTime.now().minusHours(24).minusSeconds(1),s);
        call(admin,s,"payout-account-request","after-window",Map.of("expectedVersion",1),201);
        account(s);
        call(admin,s,"bank-payout-confirmation","future",Map.of("bankTransferConfirmed",true,"paidAt",LocalDateTime.now().plusDays(1),"expectedVersion",2),400);
        call(bearer(saveMember(MemberType.FAN)),s,"hold","forbidden",Map.of("reason","x","expectedVersion",1),403);
    }
    @Test void concurrentConfirmRecordsOnlyOnce()throws Exception{
        long s=settlement();account(s);String a=admin(),b=admin();
        var executor=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try{var futures=new ArrayList<Future<Integer>>();int index=0;for(String token:List.of(a,b)){String key="concurrent"+index++;futures.add(executor.submit(()->{
            start.await();return mvc.perform(post(url(s,"bank-payout-confirmation")).header("Authorization",token).header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"bankTransferConfirmed\":true,\"expectedVersion\":0}")).andReturn().getResponse().getStatus();}));}
            start.countDown();var codes=new ArrayList<Integer>();for(var f:futures)codes.add(f.get(20,TimeUnit.SECONDS));assertThat(codes).containsExactlyInAnyOrder(200,409);
        }finally{executor.shutdownNow();}
        assertThat(jdbc.queryForObject("select count(*) from operation_audit_logs where target_type='SETTLEMENT' and target_id=? and action_type='BANK_PAYOUT_CONFIRMED'",Long.class,s)).isEqualTo(1);
    }
}
