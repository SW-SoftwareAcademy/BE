package com.jogakbo.domain.project;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TicketTimelineIntegrationTest extends ProjectLifecycleTestSupport {
    @org.springframework.beans.factory.annotation.Autowired jakarta.persistence.EntityManager em;
    @org.springframework.beans.factory.annotation.Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    @Test void timelineListsProductionStartBeforeDepartureAndRetainsActualDates() throws Exception {
        long project=saveProject("PRODUCTION",0);destination(project,"JP",1);
        var fan=saveMember(MemberType.FAN);long ticket=paidTicket(project,fan,"JP",1,"PRODUCTION");
        LocalDateTime start=LocalDateTime.now().minusDays(4),depart=start.plusDays(2);
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(tx->{
            var entity=em.find(com.jogakbo.domain.project.entity.Project.class,project);
            entity.startProduction(start);entity.completeProduction(depart);
        });
        var response=mvc.perform(get("/api/v1/participations/"+ticket).header("Authorization",bearer(fan))).andExpect(status().isOk()).andReturn();
        var timeline=json.readTree(response.getResponse().getContentAsString()).at("/data/timeline");
        assertThat(timeline.get(3).path("step").asText()).isEqualTo("PRODUCTION");
        assertThat(timeline.get(3).path("date").asText()).isEqualTo(start.toLocalDate().toString());
        assertThat(timeline.get(4).path("step").asText()).isEqualTo("DEPARTED");
        assertThat(timeline.get(4).path("date").asText()).isEqualTo(depart.toLocalDate().toString());
    }
}
