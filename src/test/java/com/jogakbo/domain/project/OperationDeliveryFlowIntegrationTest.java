package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.notification.service.PushSender;
import com.jogakbo.domain.settlement.service.SettlementCreator;
import com.jogakbo.infrastructure.firebase.LoopbackFcmServer;
import com.jogakbo.support.LoopbackSmtpServer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.*;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = {
        "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:operation_delivery_flow;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.mail.host=127.0.0.1", "spring.mail.username=smtp-test-user", "spring.mail.password=smtp-test-password",
        "spring.mail.properties.mail.smtp.auth=true", "spring.mail.properties.mail.smtp.starttls.enable=false",
        "spring.mail.properties.mail.smtp.localhost=jogakbo-test.local",
        "spring.mail.properties.mail.from=sender@example.test",
        "spring.mail.properties.mail.smtp.starttls.required=false", "spring.mail.properties.mail.smtp.timeout=2000",
        "app.mail.from=sender@example.test", "app.fcm.enabled=false", "app.payout-account.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.participation.scheduling-enabled=false", "app.settlement.repair-enabled=false"
})
@Import(OperationDeliveryFlowIntegrationTest.TransportConfiguration.class)
class OperationDeliveryFlowIntegrationTest extends ReportTestSupport {
    static final LoopbackSmtpServer smtp = smtp();
    static final LoopbackFcmServer fcm = fcm();
    @Autowired SettlementCreator creator;
    @DynamicPropertySource static void ports(DynamicPropertyRegistry p) { p.add("spring.mail.port", smtp::port); }
    @AfterAll static void close() throws IOException { smtp.close(); fcm.close(); }
    @BeforeEach void clearCapturedMessages() { smtp.reset(); fcm.reset(); }
    @TestConfiguration(proxyBeanMethods=false) static class TransportConfiguration {
        @Bean PushSender testHttpPushSender() { return fcm.sender(); }
    }

    @Test void supportAnswerReachesSmtpAndFcmWithTheActualInquiryTarget() throws Exception {
        Member fan = saveMember(MemberType.FAN); String token = bearer(fan); register(token, "flow-support-token"); String admin = admin();
        long id = data(mvc.perform(post("/api/v1/support/inquiries").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"category\":\"SHIPPING\",\"title\":\"배송 문의\",\"content\":\"송장을 확인해 주세요\"}"))
                .andExpect(status().isCreated()).andReturn()).get("inquiryId").asLong();
        var request = post("/api/v1/admin/support/inquiries/"+id+"/answer").header("Authorization",admin).header("Idempotency-Key","flow-answer")
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"배송 상태를 확인하고 안내드립니다.\",\"expectedVersion\":0}");
        mvc.perform(request).andExpect(status().isOk());
        var email = smtp.receive(Duration.ofSeconds(5)); assertThat(email).isNotNull();
        assertThat(email.recipients()).containsExactly("<"+fan.getEmail()+">");
        assertThat(email.message().getContent().toString()).contains("배송 상태를 확인하고 안내드립니다.");
        var push = receivePush(); assertThat(push.path("token").asText()).isEqualTo("flow-support-token");
        assertThat(push.at("/data/type").asText()).isEqualTo("SUPPORT_ANSWER");
        assertThat(push.at("/data/targetType").asText()).isEqualTo("SUPPORT_INQUIRY");
        assertThat(push.at("/data/targetId").asText()).isEqualTo(Long.toString(id));
        assertSent("SUPPORT_ANSWER",id);
        mvc.perform(request).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from operation_emails where purpose='SUPPORT_ANSWER' and source_id=?",Long.class,id)).isEqualTo(1);
        assertThat(smtp.submissionCount()).isEqualTo(1);
    }
    @Test void accountRequestHoldAndPayoutUseCorrectArtistAndMaskedAccount() throws Exception {
        long p=saveProject("SHIPPED",0);destination(p,"JP",1);paidTicket(p,saveMember(MemberType.FAN),"JP",1,"SHIPPED");
        jdbc.update("update project_countries set shipped_at=? where project_id=?",LocalDateTime.now(),p);creator.repair(p);
        long id=jdbc.queryForObject("select id from settlements where project_id=?",Long.class,p);
        String artist=owner(p);register(artist,"flow-artist-token");String admin=admin();
        long ownerId=jdbc.queryForObject("select member_id from artists where id=?",Long.class,artistId(p));
        String destination=members.findById(ownerId).orElseThrow().getEmail();
        mvc.perform(post("/api/v1/admin/settlements/"+id+"/payout-account-request").header("Authorization",admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}")).andExpect(status().isCreated());
        assertThat(smtp.receive(Duration.ofSeconds(5)).recipients()).containsExactly("<"+destination+">");
        var first=receivePush();assertThat(first.at("/data/targetType").asText()).isEqualTo("PAYOUT_ACCOUNT");
        assertThat(first.at("/data/targetId").asText()).isEqualTo(Long.toString(artistId(p)));assertSent("SETTLEMENT_ACCOUNT_REQUEST",id);
        mvc.perform(put("/api/v1/artists/me/payout-account").header("Authorization",artist).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bankName\":\"test bank\",\"accountNumber\":\"000000001234\",\"holderName\":\"test holder\",\"expectedVersion\":0}")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/settlements/"+id+"/hold").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"발송 확인 중입니다\",\"expectedVersion\":1}")).andExpect(status().isOk());
        assertThat(smtp.receive(Duration.ofSeconds(5)).message().getContent().toString()).contains("발송 확인 중입니다");
        assertThat(receivePush().at("/data/targetId").asText()).isEqualTo(Long.toString(id));assertSent("SETTLEMENT_ON_HOLD",id);
        mvc.perform(post("/api/v1/admin/settlements/"+id+"/bank-payout-confirmation").header("Authorization",admin)
                .header("Idempotency-Key","flow-confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"bankTransferConfirmed\":true,\"expectedVersion\":2}")).andExpect(status().isOk());
        var completed=smtp.receive(Duration.ofSeconds(5));assertThat(completed.message().getContent().toString()).doesNotContain("000000001234");
        assertThat(completed.recipients()).containsExactly("<"+destination+">");
        var last=receivePush();assertThat(last.at("/data/type").asText()).isEqualTo("SETTLEMENT_NOTICE");
        assertThat(last.at("/data/targetType").asText()).isEqualTo("SETTLEMENT");assertSent("SETTLEMENT_COMPLETED",id);
        assertThat(smtp.submissionCount()).isEqualTo(3);
    }
    @Test void paymentPreferenceSuppressesOnlyPushAndEnabledPushKeepsTicketNavigation() throws Exception {
        long p=saveProject("PAYMENT",0);jdbc.update("update projects set payment_opened_at=?,payment_deadline=? where id=?",LocalDateTime.now(),LocalDateTime.now().plusHours(20),p);
        Member fan=saveMember(MemberType.FAN);String token=bearer(fan);register(token,"flow-payment-token");
        long ticket=ticketWithPayment(p,fan,"JP",1,"PAYMENT_PENDING","WAITING");
        jdbc.update("update payments set payment_deadline=? where participation_id=?",LocalDateTime.now().plusHours(10),ticket);
        mvc.perform(patch("/api/v1/notifications/settings").header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content("{\"paymentAlert\":false}")).andExpect(status().isOk());
        String owner=owner(p);
        mvc.perform(post(PROJECTS+"/"+p+"/payment-reminders").header("Authorization",owner).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}")).andExpect(status().isOk());
        assertThat(fcm.receive(Duration.ofMillis(400))).isNull();
        assertThat(jdbc.queryForObject("select count(*) from notifications where member_id=? and notification_type='PAYMENT_REQUEST'",Long.class,fan.getId())).isEqualTo(1);
        mvc.perform(patch("/api/v1/notifications/settings").header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content("{\"paymentAlert\":true}")).andExpect(status().isOk());
        jdbc.update("update payment_reminders set sent_at=? where project_id=?",LocalDateTime.now().minusHours(24),p);
        mvc.perform(post(PROJECTS+"/"+p+"/payment-reminders").header("Authorization",owner).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}")).andExpect(status().isOk());
        var push=receivePush();assertThat(push.at("/data/targetType").asText()).isEqualTo("PARTICIPATION");
        assertThat(push.at("/data/targetId").asText()).isEqualTo(Long.toString(ticket));assertThat(smtp.submissionCount()).isZero();
    }
    private void register(String token,String device) throws Exception {
        mvc.perform(put("/api/v1/notifications/devices").header("Authorization",token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("platform","ANDROID","pushToken",device)))).andExpect(status().isOk());
    }
    private JsonNode receivePush() throws InterruptedException {var m=fcm.receive(Duration.ofSeconds(5));assertThat(m).isNotNull();return m;}
    private void assertSent(String purpose,long id){await().atMost(Duration.ofSeconds(5)).untilAsserted(()->assertThat(sqlString("select status from operation_emails where purpose=? and source_id=?",purpose,id)).isEqualTo("SENT"));}
    private static LoopbackSmtpServer smtp(){try{return new LoopbackSmtpServer();}catch(IOException e){throw new UncheckedIOException(e);}}
    private static LoopbackFcmServer fcm(){try{return new LoopbackFcmServer();}catch(IOException e){throw new UncheckedIOException(e);}}
}
