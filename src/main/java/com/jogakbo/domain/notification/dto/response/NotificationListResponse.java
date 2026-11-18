package com.jogakbo.domain.notification.dto.response;

import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.global.common.PageInfo;
import org.springframework.data.domain.Page;

import java.time.LocalDateTime;
import java.util.List;

public record NotificationListResponse(long unreadCount, List<Item> content, PageInfo pageInfo) {
    public static NotificationListResponse from(Page<Notification> page, long unreadCount) {
        return new NotificationListResponse(unreadCount, page.map(Item::from).getContent(), PageInfo.from(page));
    }

    public record Item(long notificationId, Notification.Type type, String title, String body, boolean isRead,
                       Target target, LocalDateTime createdAt) {
        private static Item from(Notification notification) {
            Target target = notification.getTargetType() == null || notification.getTargetId() == null
                    ? null : new Target(notification.getTargetType(), notification.getTargetId());
            return new Item(notification.getId(), notification.getType(), notification.getTitle(), notification.getBody(),
                    notification.isRead(), target, notification.getCreatedAt());
        }
    }

    public record Target(Notification.TargetType type, long id) {
    }
}
