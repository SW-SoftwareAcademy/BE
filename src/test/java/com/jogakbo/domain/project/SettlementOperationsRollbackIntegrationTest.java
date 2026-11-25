package com.jogakbo.domain.project;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.settlement.service.SettlementCreator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import java.time.LocalDateTime;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@TestPropertySource(properties={"spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:settlement_rollback;MODE=MySQL;DB_CLOSE_DELAY=-1}"})
class SettlementOperationsRollbackIntegrationTest extends ReportTestSupport {
    @MockitoSpyBean NotificationPublisher publisher;
    @Autowired SettlementCreator creator;
    @Test void inquiryAnswerFailureRollsBackDomainOutboxAuditAndCanRetry()throws Exception{
        String fan=bearer(saveMember(MemberType.FAN)),admin=admin();
        long id=data(mvc.perform(post(SupportInquiryIntegrationTest.URL).header("Authorization",fan).contentType(MediaType.APPLICATION_JSON)
                .content("{\"category\":\"PAYMENT\",\"title\":\"문의\",\"content\":\"본문\"}")).andExpect(status().isCreated()).andReturn()).get("inquiryId").asLong();
        doThrow(new IllegalStateException("test notification failure")).when(publisher).publish(anyLong(),any(),any());
        try{mvc.perform(post(SupportInquiryIntegrationTest.ADMIN_URL+"/"+id+"/answer").header("Authorization",admin).header("Idempotency-Key","rollback-answer")
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"답변\",\"expectedVersion\":0}")).andExpect(status().isInternalServerError());}
        finally{reset(publisher);}
        assertThat(sqlString("select status from support_inquiries where id=?",id)).isEqualTo("WAITING");
        assertThat(jdbc.queryForObject("select count(*) from operation_emails where purpose='SUPPORT_ANSWER' and source_id=?",Long.class,id)).isZero();
        mvc.perform(post(SupportInquiryIntegrationTest.ADMIN_URL+"/"+id+"/answer").header("Authorization",admin).header("Idempotency-Key","rollback-answer")
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"답변\",\"expectedVersion\":0}")).andExpect(status().isOk());
    }
    @Test void holdNotificationFailureRollsBackSettlementAndAudit()throws Exception{
        long p=saveProject("SHIPPED",0);destination(p,"JP",1);paidTicket(p,saveMember(MemberType.FAN),"JP",1,"SHIPPED");
        jdbc.update("update project_countries set shipped_at=? where project_id=?",LocalDateTime.now(),p);creator.repair(p);
        long id=jdbc.queryForObject("select id from settlements where project_id=?",Long.class,p);String admin=admin();
        doThrow(new IllegalStateException("test notification failure")).when(publisher).publish(anyLong(),any(),any());
        try{mvc.perform(post("/api/v1/admin/settlements/"+id+"/hold").header("Authorization",admin).header("Idempotency-Key","rollback-hold")
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"확인중\",\"expectedVersion\":0}")).andExpect(status().isInternalServerError());}
        finally{reset(publisher);}
        assertThat(sqlString("select status from settlements where id=?",id)).isEqualTo("WAITING");
        assertThat(jdbc.queryForObject("select count(*) from operation_audit_logs where target_type='SETTLEMENT' and target_id=?",Long.class,id)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from operation_emails where purpose='SETTLEMENT_ON_HOLD' and source_id=?",Long.class,id)).isZero();
    }
}
