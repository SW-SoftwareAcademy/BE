package com.jogakbo.domain.notification.repository;

import com.jogakbo.domain.notification.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    Page<Notification> findByMemberIdOrderByCreatedAtDescIdDesc(Long memberId, Pageable pageable);

    long countByMemberIdAndReadFalse(Long memberId);

    @Modifying
    @Query("update Notification n set n.read = true, n.readAt = :now where n.memberId = :memberId and n.read = false")
    int markAllRead(Long memberId, LocalDateTime now);

    @Modifying
    @Query("""
            update Notification n set n.read = true, n.readAt = :now
            where n.memberId = :memberId and n.read = false and n.id in :ids
            """)
    int markRead(Long memberId, Collection<Long> ids, LocalDateTime now);
}
