package com.jogakbo.domain.notification;

import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class NotificationRetentionIntegrationTest extends NotificationApiTestSupport {
    @Autowired NotificationRepository notifications;
    @Value("${spring.jpa.properties.hibernate.jdbc.time_zone}") String jdbcTimeZone;

    LocalDateTime db(LocalDateTime value) {
        return LocalDateTime.ofInstant(value.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.of(jdbcTimeZone));
    }

    long add(long member) {
        return notifications.saveAndFlush(new Notification(member, Notification.Type.PAYMENT_REQUEST, "결제", null, null, null)).getId();
    }

    @Test
    void 목록과_집계와_읽음에서_90일_경과와_삭제한_알림을_제외한다() throws Exception {
        var fan = saveFan(); var token = bearer(fan);
        long old = add(fan.getId()), visible = add(fan.getId()), deleted = add(fan.getId());
        jdbc.update("update notifications set created_at=? where id=?", LocalDateTime.now().minusDays(91), old);
        mvc.perform(delete("/api/v1/notifications/{id}", deleted).header("Authorization", token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/notifications").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].notificationId").value(visible))
                .andExpect(jsonPath("$.data.unreadCount").value(1)).andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));
        mvc.perform(patch("/api/v1/notifications/read").header("Authorization", token)
                .contentType("application/json").content("{\"all\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unreadCount").value(0));
        assertThat(notifications.findById(old).orElseThrow().isRead()).isFalse();
        assertThat(notifications.findById(deleted).orElseThrow().isRead()).isFalse();
        assertThat(notifications.findById(visible).orElseThrow().isRead()).isTrue();
    }

    @Test
    void 삭제는_본인만_변경하고_반복요청과_존재여부를_구분하지_않는다() throws Exception {
        var fan = saveFan(); var token = bearer(fan);
        long mine = add(fan.getId()), foreign = add(saveFan().getId());
        for (long id : new long[]{foreign, mine, mine, Long.MAX_VALUE}) {
            mvc.perform(delete("/api/v1/notifications/{id}", id).header("Authorization", token)).andExpect(status().isNoContent());
        }
        var deletedAt = notifications.findById(mine).orElseThrow().getDeletedAt();
        assertThat(deletedAt).isNotNull();
        assertThat(notifications.findById(foreign).orElseThrow().getDeletedAt()).isNull();
        add(fan.getId());
        mvc.perform(delete("/api/v1/notifications").header("Authorization", token)).andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/notifications").header("Authorization", token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/notifications").header("Authorization", token))
                .andExpect(jsonPath("$.data.content").isEmpty()).andExpect(jsonPath("$.data.unreadCount").value(0));
        assertThat(notifications.findById(mine).orElseThrow().getDeletedAt()).isEqualTo(deletedAt);
        assertThat(notifications.findById(foreign).orElseThrow().getDeletedAt()).isNull();
    }

    @Test
    void 정확히_90일_경계는_제외하며_직후는_포함한다() {
        var fan = saveFan(); long at = add(fan.getId()), after = add(fan.getId());
        var cutoff = LocalDateTime.of(2026, 1, 1, 0, 0);
        jdbc.update("update notifications set created_at=? where id=?", db(cutoff), at);
        jdbc.update("update notifications set created_at=? where id=?", db(cutoff.plusSeconds(1)), after);
        assertThat(notifications.findVisible(fan.getId(), cutoff, PageRequest.of(0, 20)).getContent())
                .extracting(Notification::getId).containsExactly(after);
        assertThat(notifications.countVisibleUnread(fan.getId(), cutoff)).isEqualTo(1);
    }

    @Test
    void 삭제는_인증과_양수_ID를_요구한다() throws Exception {
        mvc.perform(delete("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/notifications/1")).andExpect(status().isUnauthorized());
        var token = bearer(saveFan());
        for (String id : new String[]{"0", "-1", "abc", "999999999999999999999"}) {
            mvc.perform(delete("/api/v1/notifications/" + id).header("Authorization", token)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void Swagger에_삭제_204응답을_문서화한다() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/notifications'].delete.responses['204']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/notifications/{notificationId}'].delete.responses['204']").exists());
    }
}
