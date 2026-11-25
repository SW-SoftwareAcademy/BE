package com.jogakbo.domain.project;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class AdminPaymentQueryIntegrationTest extends ReportTestSupport {
    @Test void actualPaymentAndRefundStatesStaySeparateAndNumberSearchWorks()throws Exception{
        String admin=admin();long p=saveProject("TAKEN_DOWN",0);long t=paidTicket(p,saveMember(MemberType.FAN),"JP",1,"PRODUCTION");
        long pay=jdbc.queryForObject("select id from payments where participation_id=?",Long.class,t);
        jdbc.update("insert into moderation_refund_work(project_id,actor_id,reason,status,created_at) values(?,1,'policy','POLICY_PENDING',?)",p,LocalDateTime.now());
        var detail=data(mvc.perform(get("/api/v1/admin/payments/"+pay).header("Authorization",admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID")).andExpect(jsonPath("$.data.refund.status").value("PENDING"))
                .andExpect(jsonPath("$.data.refundQuote.available").value(false)).andExpect(jsonPath("$.data.ledger.confirmations").isEmpty())
                .andExpect(jsonPath("$.data.retry.manualRetryAllowed").value(false)).andReturn());
        String number=detail.get("paymentNumber").asText();
        mvc.perform(get("/api/v1/admin/payments").param("keyword",number).header("Authorization",admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].paymentId").value(pay)).andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));
        mvc.perform(get("/api/v1/admin/payments").param("bucket","ALL").param("keyword","%_").header("Authorization",admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        mvc.perform(get("/api/v1/admin/payments/"+pay).header("Authorization",bearer(saveMember(MemberType.FAN)))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/payments/999999999").header("Authorization",admin)).andExpect(status().isNotFound());
    }
    @Test void failedAndRefundedBucketsUseRealRows()throws Exception{
        String admin=admin();long p=saveProject("PAYMENT",0);long t=ticketWithPayment(p,saveMember(MemberType.FAN),"JP",1,"PAYMENT_PENDING","FAILED");
        long pay=jdbc.queryForObject("select id from payments where participation_id=?",Long.class,t);
        mvc.perform(get("/api/v1/admin/payments").param("bucket","PAYMENT_FAILED").header("Authorization",admin)).andExpect(status().isOk());
        jdbc.update("update payments set status='REFUNDED',refunded_amount=11500,refunded_at=? where id=?",LocalDateTime.now(),pay);
        mvc.perform(get("/api/v1/admin/payments/"+pay).header("Authorization",admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refund.status").value("COMPLETED")).andExpect(jsonPath("$.data.refund.remainingAmount").value(0));
    }
}
