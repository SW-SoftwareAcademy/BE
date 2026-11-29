package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.dto.request.NotificationReadRequest.Selection;
import com.jogakbo.domain.notification.dto.response.NotificationListResponse;
import com.jogakbo.domain.notification.dto.response.NotificationReadResponse;
import com.jogakbo.domain.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationInboxService {
    private static final int READ_BATCH_SIZE = 500;
    public static final int RETENTION_DAYS = 90;

    private final NotificationRepository notifications;
    private final MemberAccess members;

    @Transactional(readOnly = true)
    public NotificationListResponse list(Long memberId, PageRequest page) {
        members.findUser(memberId);
        LocalDateTime cutoff = LocalDateTime.now().minusDays(RETENTION_DAYS);
        return NotificationListResponse.from(notifications.findVisible(memberId, cutoff, page),
                notifications.countVisibleUnread(memberId, cutoff));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public NotificationReadResponse markRead(Long memberId, Selection selection) {
        members.lockUser(memberId);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime cutoff = now.minusDays(RETENTION_DAYS);
        if (selection.all()) {
            notifications.markAllRead(memberId, now, cutoff);
        } else {
            List<Long> ids = selection.ids();
            for (int offset = 0; offset < ids.size(); offset += READ_BATCH_SIZE) {
                notifications.markRead(memberId, ids.subList(offset, Math.min(offset + READ_BATCH_SIZE, ids.size())),
                        now, cutoff);
            }
        }
        return new NotificationReadResponse(notifications.countVisibleUnread(memberId, cutoff));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long memberId, Long notificationId) {
        members.lockUser(memberId);
        notifications.hide(memberId, notificationId, LocalDateTime.now());
    }
}
