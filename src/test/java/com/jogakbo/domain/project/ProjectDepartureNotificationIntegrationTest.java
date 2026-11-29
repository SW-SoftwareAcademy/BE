package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProjectDepartureNotificationIntegrationTest extends ProjectLifecycleTestSupport {
    @MockitoSpyBean NotificationPublisher notifications;

    long ready() {
        long project = saveProject("PRODUCTION", 0);
        destination(project, "JP", 3);
        return project;
    }
    long count(long project) {
        return jdbc.queryForObject("select count(*) from notifications n join participations t on n.target_id=t.id where t.project_id=? and n.notification_type='PROJECT_DEPARTED'", Long.class, project);
    }

    @Test
    void 결제한_유효_팬에게만_출항_알림을_저장하고_동시_완료는_한번만_발행한다() throws Exception {
        long project = ready(); var fan = saveMember(MemberType.FAN);
        long ticket = paidTicket(project, fan, "JP", 1, "PRODUCTION");
        ticketWithPayment(project, saveMember(MemberType.FAN), "JP", 2, "PRODUCTION", "WAITING");
        paidTicket(project, saveMember(MemberType.FAN), "JP", 3, "CANCELLED");
        var suspended = saveMember(MemberType.FAN);
        paidTicket(project, suspended, "JP", 4, "PRODUCTION");
        jdbc.update("update members set status='SUSPENDED' where id=?", suspended.getId());
        var artist = owner(project); long version = version(project);
        var start = new CountDownLatch(1);
        Callable<Integer> complete = () -> { start.await(); return mvc.perform(updateStatus(artist, project, "COMPLETE_PRODUCTION", version)).andReturn().getResponse().getStatus(); };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(complete); var second = pool.submit(complete); start.countDown();
            assertThat(java.util.List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        assertThat(count(project)).isEqualTo(1);
        mvc.perform(get("/api/v1/notifications").header("Authorization", bearer(fan)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].type").value("PROJECT_DEPARTED"))
                .andExpect(jsonPath("$.data.content[0].target.type").value("PARTICIPATION"))
                .andExpect(jsonPath("$.data.content[0].target.id").value(ticket));
    }

    @Test
    void 알림저장이_실패하면_출항도_롤백하고_재시도는_정상_발행한다() throws Exception {
        long project = ready(); paidTicket(project, saveMember(MemberType.FAN), "JP", 1, "PRODUCTION");
        String artist = owner(project); long version = version(project);
        doAnswer(call -> { call.callRealMethod(); throw new IllegalStateException("notification failure"); })
                .when(notifications).publish(anyLong(), any(), any());
        try {
            mvc.perform(updateStatus(artist, project, "COMPLETE_PRODUCTION", version)).andExpect(status().isInternalServerError());
        } finally { doCallRealMethod().when(notifications).publish(anyLong(), any(), any()); }
        assertThat(count(project)).isZero();
        assertThat(jdbc.queryForObject("select departed_at from projects where id=?", java.sql.Timestamp.class, project)).isNull();
        mvc.perform(updateStatus(artist, project, "COMPLETE_PRODUCTION", version)).andExpect(status().isOk());
        assertThat(count(project)).isEqualTo(1);
    }
}
