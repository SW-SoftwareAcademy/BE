package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.participation.entity.PaymentRefund;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.participation.repository.PaymentRefundRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import java.time.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties={"spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:qa_followup;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "app.exchange.krw-per-usd=1000", "app.exchange.jpy-per-usd=100"})
class QaFollowupIntegrationTest extends ReportTestSupport {
    @Value("${spring.jpa.properties.hibernate.jdbc.time_zone}") String jdbcZone;
    @Autowired ParticipationPaymentRepository payments;
    @Autowired ParticipationRepository tickets;
    @Autowired PaymentRefundRepository refunds;
    LocalDateTime db(Instant value) { return LocalDateTime.ofInstant(value,ZoneId.of(jdbcZone)); }
    long paymentProject() {
        long id=saveProject("PAYMENT",0); destination(id,"JP",2);
        jdbc.update("update projects set payment_opened_at=?,payment_deadline=? where id=?",
                db(Instant.now().minusSeconds(3600)), db(Instant.now().plusSeconds(172800)),id);
        return id;
    }

    @Test void expiredUnpaidTicketsLeaveBothTheActiveChipAndItsPageButApprovalHoldsRemain() throws Exception {
        var fan=saveMember(MemberType.FAN);String auth=bearer(fan);
        long project=paymentProject();
        long expired=ticketWithPayment(project,fan,"JP",1,"PAYMENT_PENDING","WAITING");
        long valid=ticketWithPayment(project,fan,"JP",2,"PAYMENT_PENDING","WAITING");
        jdbc.update("update payments set payment_deadline=? where participation_id=?",db(Instant.now().minusSeconds(60)),expired);
        jdbc.update("update payments set payment_deadline=? where participation_id=?",db(Instant.now().plusSeconds(3600)),valid);
        mvc.perform(get("/api/v1/participations/me").header("Authorization",auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.counts.PAYMENT_PENDING").value(1))
                .andExpect(jsonPath("$.data.pendingPayment.count").value(1))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].participationId").value(valid));
        mvc.perform(get("/api/v1/participations/me").header("Authorization",auth).param("tab","PAST").param("status","PAYMENT_EXPIRED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.counts.PAYMENT_EXPIRED").value(1))
                .andExpect(jsonPath("$.data.content[0].displayState").value("PAYMENT_EXPIRED"));
        mvc.perform(get("/api/v1/participations/"+expired).header("Authorization",auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayState").value("PAYMENT_EXPIRED"));
        assertThat(jdbc.queryForObject("select status from participations where id=?",String.class,expired)).isEqualTo("PAYMENT_PENDING");
        jdbc.update("update payments set last_failure_code='CARD_APPROVAL_REVIEW' where participation_id=?",expired);
        mvc.perform(get("/api/v1/participations/me").header("Authorization",auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.counts.PAYMENT_PENDING").value(2))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2));
    }

    @Test void studioDetailAndReminderResponseShareAvailabilityAndDistinctRecipientCount() throws Exception {
        long project=paymentProject();long ticket=ticketWithPayment(project,saveMember(MemberType.FAN),"JP",1,"PAYMENT_PENDING","WAITING");
        jdbc.update("update payments set payment_deadline=? where participation_id=?",db(Instant.now().plusSeconds(3600)),ticket);
        String owner=owner(project);
        mvc.perform(get("/api/v1/artists/me/projects/"+project).header("Authorization",owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.canRemind").value(true));
        mvc.perform(post("/api/v1/projects/"+project+"/payment-reminders").header("Authorization",owner)
                .header("Idempotency-Key","qa-followup-reminder").contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":"+version(project)+"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.recipientCount").value(1))
                .andExpect(jsonPath("$.data.nextReminderAvailableAt").isNotEmpty());
        mvc.perform(get("/api/v1/artists/me/projects/"+project).header("Authorization",owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.canRemind").value(false))
                .andExpect(jsonPath("$.data.nextReminderAvailableAt").isNotEmpty());
    }

    @Test void refundAndTicketGoalHaveTheMembersDisplayCurrencyWithoutChangingWonAmounts() throws Exception {
        long project=paymentProject();var fan=saveMember(MemberType.FAN);
        jdbc.update("update members set display_currency='JPY' where id=?",fan.getId());
        long ticket=paidTicket(project,fan,"JP",1,"DEPARTURE_PENDING");
        refunds.save(PaymentRefund.open(payments.findByParticipationId(ticket).orElseThrow(),
                tickets.findByIdAndMemberId(ticket,fan.getId()).orElseThrow(),PaymentRefund.Reason.PAYMENT_INCOMPLETE,LocalDateTime.now()));
        String auth=bearer(fan);
        mvc.perform(get("/api/v1/participations/"+ticket+"/payment").header("Authorization",auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.refund.amount").value(11500))
                .andExpect(jsonPath("$.data.refund.displayAmount.currency").value("JPY"))
                .andExpect(jsonPath("$.data.refund.displayAmount.amount").value(1150));
        mvc.perform(get("/api/v1/participations/"+ticket).header("Authorization",auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.project.goalAmount").value(315000))
                .andExpect(jsonPath("$.data.project.displayGoalAmount.currency").value("JPY"))
                .andExpect(jsonPath("$.data.project.displayGoalAmount.amount").value(31500));
        mvc.perform(get("/api/v1/participations/"+ticket).header("Authorization",bearer(saveMember(MemberType.FAN))))
                .andExpect(status().isNotFound());
    }

    @Test void aMemberWithoutAWalletHasZeroWithdrawalBalance() throws Exception {
        var fan=saveMember(MemberType.FAN);
        mvc.perform(get("/api/v1/members/me/withdrawal-check").header("Authorization",bearer(fan)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.blockers.walletBalanceUsdc").value("0"))
                .andExpect(jsonPath("$.data.withdrawable").value(true));
        assertThat(jdbc.queryForObject("select count(*) from wallets where member_id=?",Long.class,fan.getId())).isZero();
    }

    @Test void swaggerContainsAllNewReadFieldsAndAdministratorActions() throws Exception {
        var result=mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        var doc=json.readTree(result.getResponse().getContentAsString());
        assertThat(doc.path("paths").path("/api/v1/admin/payments/{paymentId}/approval-confirmation").has("post")).isTrue();
        assertThat(doc.path("paths").path("/api/v1/admin/payments/{paymentId}/approval-cancellation").has("post")).isTrue();
        assertThat(doc.path("paths").path("/api/v1/web3/admin/orders/{participationId}").has("get")).isTrue();
        String schemas=doc.path("components").path("schemas").toString();
        assertThat(schemas).contains("recipientCount","canRemind","displayAmount","displayGoalAmount","mine","projectVersion");
    }
}
