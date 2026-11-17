package com.jogakbo.domain.notification;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationInboxIntegrationTest extends NotificationApiTestSupport {
    private static final String INBOX = "/api/v1/notifications";
    private static final String READ = INBOX + "/read";

    @Autowired NotificationRepository notifications;

    @Test
    void pagesOnlyOwnNotificationsAndCountsUnreadAcrossPages() throws Exception {
        Member fan = saveFan();
        String access = bearer(fan);
        long earlierId = addNotification(fan, "first");
        long latestId = addNotification(fan, "second");
        addNotification(saveFan(), "someone else's notification");
        jdbc.update("UPDATE notifications SET created_at = ? WHERE id IN (?, ?)",
                LocalDateTime.of(2026, 11, 13, 15, 0), earlierId, latestId);

        mvc.perform(get(INBOX).header("Authorization", access).param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].notificationId").value(latestId))
                .andExpect(jsonPath("$.data.content[0].isRead").value(false))
                .andExpect(jsonPath("$.data.content[0].target.type").value("PROJECT"))
                .andExpect(jsonPath("$.data.content[0].target.id").value(3))
                .andExpect(jsonPath("$.data.unreadCount").value(2))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2));

        mvc.perform(get(INBOX).header("Authorization", access).param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].notificationId").value(earlierId))
                .andExpect(jsonPath("$.data.unreadCount").value(2));
        mvc.perform(get(INBOX).header("Authorization", bearer(saveFan())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.pageInfo.size").value(20))
                .andExpect(jsonPath("$.data.unreadCount").value(0));
    }

    @Test
    void marksOnlyOwnedUnreadRowsAndKeepsOriginalReadTimeOnRetry() throws Exception {
        Member fan = saveFan();
        Member other = saveFan();
        String access = bearer(fan);
        long own = addNotification(fan, "selected");
        long remaining = addNotification(fan, "remaining");
        long foreign = addNotification(other, "foreign");
        String selection = """
                {"notificationIds":[%d,%d,%d,%d]}
                """.formatted(own, own, foreign, Long.MAX_VALUE);
        mvc.perform(patch(READ).header("Authorization", access).contentType("application/json").content(selection))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unreadCount").value(1));
        LocalDateTime consumed = notifications.findById(own).orElseThrow().getReadAt();
        assertThat(consumed).isNotNull();

        mvc.perform(patch(READ).header("Authorization", access).contentType("application/json").content(selection))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unreadCount").value(1));
        assertThat(notifications.findById(own).orElseThrow().getReadAt()).isEqualTo(consumed);
        mvc.perform(patch(READ).header("Authorization", access).contentType("application/json")
                        .content("{\"all\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unreadCount").value(0));

        assertThat(notifications.findById(remaining).orElseThrow().isRead()).isTrue();
        assertThat(notifications.findById(foreign).orElseThrow().isRead()).isFalse();
    }

    @Test
    void validatesPageAndReadRequestsAndDocumentsTheInbox() throws Exception {
        String access = bearer(saveFan());
        mvc.perform(get(INBOX)).andExpect(status().isUnauthorized());
        mvc.perform(get(INBOX).param("size", "51").header("Authorization", access))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        for (String body : new String[]{"{}", "{\"all\":\"true\"}", "{\"notificationIds\":[1.5]}"}) {
            mvc.perform(patch(READ).header("Authorization", access).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        }
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + INBOX + "'].get").exists())
                .andExpect(jsonPath("$.paths['" + READ + "'].patch").exists())
                .andExpect(jsonPath("$.components.schemas.NotificationReadRequest.properties.notificationIds.type")
                        .value("array"));
    }

    private long addNotification(Member fan, String title) {
        return notifications.saveAndFlush(new Notification(fan.getId(), Notification.Type.NEW_PROJECT, title,
                null, Notification.TargetType.PROJECT, 3L)).getId();
    }
}
