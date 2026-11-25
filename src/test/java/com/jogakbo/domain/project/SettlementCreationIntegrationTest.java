package com.jogakbo.domain.project;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.settlement.service.SettlementCreator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.LocalDateTime;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class SettlementCreationIntegrationTest extends ReportTestSupport {
    @Autowired SettlementCreator creator;
    long shipped(){
        long p=saveProject("SHIPPED",0);destination(p,"JP",3);
        jdbc.update("update project_countries set shipped_at=? where project_id=?",LocalDateTime.of(2026,11,14,23,59,59),p);
        return p;
    }
    @Test void paidItemAmountsOnlySplitAndSnapshot()throws Exception{
        long p=shipped();long card=paidTicket(p,saveMember(MemberType.FAN),"JP",1,"SHIPPED");
        long usdc=paidTicket(p,saveMember(MemberType.FAN),"JP",2,"SHIPPED");
        jdbc.update("update payments set item_amount=10509 where participation_id=?",card);
        jdbc.update("update payments set payment_method_type='USDC',item_amount=10009 where participation_id=?",usdc);
        ticketWithPayment(p,saveMember(MemberType.FAN),"JP",3,"SHIPPED","REFUNDED");
        creator.repair(p);creator.repair(p);
        assertThat(jdbc.queryForObject("select count(*) from settlements where project_id=?",Long.class,p)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select card_gross from settlements where project_id=?",Long.class,p)).isEqualTo(10509);
        assertThat(jdbc.queryForObject("select card_fee from settlements where project_id=?",Long.class,p)).isEqualTo(1050);
        assertThat(jdbc.queryForObject("select usdc_net from settlements where project_id=?",Long.class,p)).isEqualTo(9009);
        assertThat(sqlString("select usdc_payout_status from settlements where project_id=?",p)).isEqualTo("INTEGRATION_PENDING");
        long id=jdbc.queryForObject("select id from settlements where project_id=?",Long.class,p);
        var detail=data(mvc.perform(get("/api/v1/artists/me/settlements/"+id).header("Authorization",owner(p))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.netAmount").value(9459)).andExpect(jsonPath("$.data.usdc.payoutAmountUsdc").isEmpty()).andReturn());
        // Use the API/JPA business timestamps: raw JdbcTemplate Timestamp reads use the JVM zone,
        // whereas Hibernate uses the configured Asia/Seoul JDBC calendar.
        var shippedAt=LocalDateTime.parse(detail.get("allCountriesShippedAt").asText());
        assertThat(LocalDateTime.parse(detail.get("dueAt").asText())).isEqualTo(shippedAt.toLocalDate().plusDays(3).atTime(23,59,59));
        mvc.perform(get("/api/v1/artists/me/settlements/"+id).header("Authorization",owner(saveProject("RECRUITING",0)))).andExpect(status().isNotFound());
        jdbc.update("update payments set item_amount=999 where participation_id=?",card);creator.repair(p);
        assertThat(jdbc.queryForObject("select card_gross from settlements where project_id=?",Long.class,p)).isEqualTo(10509);
    }
    @Test void missingShipmentEvidenceDoesNotFabricateSettlement()throws Exception{
        long p=shipped();paidTicket(p,saveMember(MemberType.FAN),"US",1,"SHIPPED");creator.repair(p);
        assertThat(jdbc.queryForObject("select count(*) from settlements where project_id=?",Long.class,p)).isZero();
        mvc.perform(get("/api/v1/artists/me/settlements").header("Authorization",owner(p))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].status").value("NOT_SETTLED")).andExpect(jsonPath("$.data.content[0].netAmount").isEmpty());
        mvc.perform(get("/api/v1/artists/me/settlements?month=bad").header("Authorization",owner(p))).andExpect(status().isBadRequest());
    }
}
