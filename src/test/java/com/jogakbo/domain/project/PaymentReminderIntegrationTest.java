package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PaymentReminderIntegrationTest extends ReportTestSupport {
    long paymentProject() {
        long id = saveProject("PAYMENT", 0);
        jdbc.update("update projects set payment_opened_at=?,payment_deadline=? where id=?", LocalDateTime.now(), LocalDateTime.now().plusHours(20), id);
        return id;
    }
    long pending(long project, int number) {
        long ticket = ticketWithPayment(project, saveMember(MemberType.FAN), "JP", number, "PAYMENT_PENDING", "WAITING");
        jdbc.update("update payments set payment_deadline=? where participation_id=?",LocalDateTime.now().plusHours(10),ticket);
        return ticket;
    }
    int send(String token, long id, String key, long version) throws Exception {
        return mvc.perform(post(PROJECTS+"/"+id+"/payment-reminders").header("Authorization",token).header("Idempotency-Key",key)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("expectedVersion",version))))
                .andReturn().getResponse().getStatus();
    }
    @Test void dashboardIsOwnedAndIncludesActualProgress() throws Exception {
        long id=paymentProject(); pending(id,1);
        mvc.perform(get("/api/v1/artists/me/dashboard").header("Authorization",owner(id)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.todoCount").value(1))
                .andExpect(jsonPath("$.data.todos[0].pendingCount").value(1)).andExpect(jsonPath("$.data.todos[0].pendingQuantity").value(1));
        long other=saveProject("RECRUITING",0);
        mvc.perform(get("/api/v1/artists/me/dashboard").header("Authorization",owner(other))).andExpect(jsonPath("$.data.todoCount").value(0));
        mvc.perform(get("/api/v1/artists/me/dashboard")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/artists/me/dashboard").header("Authorization",bearer(saveMember(MemberType.FAN)))).andExpect(status().isForbidden());
    }
    @Test void dashboardCountsMatchManagementEvenWhenIndividualPaymentDeadlinePassed() throws Exception {
        long id=paymentProject();
        long ticket=pending(id,1);
        jdbc.update("update participations set quantity=6 where id=?",ticket);
        jdbc.update("update payments set payment_deadline=? where participation_id=?",LocalDateTime.now().minusMinutes(1),ticket);
        String owner=owner(id);
        mvc.perform(get("/api/v1/artists/me/projects/"+id).header("Authorization",owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pendingCount").value(1));
        mvc.perform(get("/api/v1/artists/me/dashboard").header("Authorization",owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.todos[0].pendingCount").value(1))
                .andExpect(jsonPath("$.data.todos[0].pendingQuantity").value(6))
                .andExpect(jsonPath("$.data.todos[0].canRemind").value(false));
        assertThat(send(owner,id,"expired-pending",version(id))).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from notifications where target_id=? and notification_type='PAYMENT_REQUEST'",Long.class,ticket)).isZero();
    }
    @Test void replayAndSharedCooldownDoNotDuplicateNotifications() throws Exception {
        long id=paymentProject(); long t=pending(id,1); String token=owner(id); long v=version(id);
        assertThat(send(token,id,"first",v)).isEqualTo(200);
        assertThat(send(token,id,"first",v)).isEqualTo(200);
        assertThat(send(token,id,"first",v+1)).isEqualTo(409);
        assertThat(send(admin(),id,"second",v)).isEqualTo(429);
        assertThat(jdbc.queryForObject("select count(*) from notifications where target_id=? and notification_type='PAYMENT_REQUEST'",Long.class,t)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from payment_reminders where project_id=?",Long.class,id)).isEqualTo(1);
    }
    @Test void approvalReviewAndCancellationPendingAreNeverSentAnotherPaymentReminder() throws Exception {
        long id=paymentProject(); long t=pending(id,1); String owner=owner(id);
        for(String failure:List.of("CARD_APPROVAL_REVIEW","CARD_CANCELLATION_PENDING","CARD_APPROVAL_CANCELLED")){
            jdbc.update("update payments set last_failure_code=? where participation_id=?",failure,t);
            assertThat(send(owner,id,"blocked-"+failure,version(id))).isEqualTo(200);
        }
        assertThat(jdbc.queryForObject("select count(*) from notifications where target_id=? and notification_type='PAYMENT_REQUEST'",Long.class,t)).isZero();
    }
    @Test void zeroRecipientsConsumesNoCooldownAndStaleOrOtherOwnerRejects() throws Exception {
        long id=paymentProject(); String token=owner(id);
        assertThat(send(token,id,"empty",version(id))).isEqualTo(200);
        assertThat(jdbc.queryForObject("select sum(recipient_count) from payment_reminders where project_id=?",Long.class,id)).isZero();
        assertThat(send(token,id,"stale",version(id)+1)).isEqualTo(409);
        assertThat(send(owner(saveProject("PAYMENT",0)),id,"hidden",version(id))).isEqualTo(404);
        long t=pending(id,1); jdbc.update("update payments set payment_deadline=? where participation_id=?",LocalDateTime.now().minusSeconds(1),t);
        assertThat(send(token,id,"expired",version(id))).isEqualTo(200);
        // Keep the raw JDBC fixture beyond the configured KST calendar conversion in UTC runs.
        jdbc.update("update payments set payment_deadline=? where participation_id=?",LocalDateTime.now().plusHours(10),t);
        assertThat(send(token,id,"empty",version(id))).isEqualTo(200);
        assertThat(jdbc.queryForObject("select sum(recipient_count) from payment_reminders where project_id=?",Long.class,id)).isZero();
        assertThat(send(token,id,"now-send",version(id))).isEqualTo(200);
        assertThat(jdbc.queryForObject("select sum(recipient_count) from payment_reminders where project_id=?",Long.class,id)).isEqualTo(1);
    }
    @Test void concurrentRequestsSendOnce() throws Exception {
        long id=paymentProject(); pending(id,1); String token=owner(id); long v=version(id);
        var executor=Executors.newFixedThreadPool(2); var start=new CountDownLatch(1);
        try {
            var futures=new ArrayList<Future<Integer>>();
            for(int i=0;i<2;i++){String key="parallel"+i; futures.add(executor.submit(()->{start.await();return send(token,id,key,v);}));}
            start.countDown(); var codes=new ArrayList<Integer>();for(var f:futures)codes.add(f.get(20,TimeUnit.SECONDS));
            assertThat(codes).containsExactlyInAnyOrder(200,429);
        } finally {executor.shutdownNow();}
    }
}
