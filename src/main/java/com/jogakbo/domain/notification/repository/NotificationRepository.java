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
    @Query("select n from Notification n where n.memberId = :memberId and n.deletedAt is null and n.createdAt > :cutoff order by n.createdAt desc, n.id desc")
    Page<Notification> findVisible(Long memberId, LocalDateTime cutoff, Pageable pageable);

    @Query("select count(n) from Notification n where n.memberId = :memberId and n.deletedAt is null and n.createdAt > :cutoff and n.read = false")
    long countVisibleUnread(Long memberId, LocalDateTime cutoff);

    @Modifying
    @Query("update Notification n set n.deletedAt = :now where n.memberId = :memberId and n.deletedAt is null and (:id is null or n.id = :id)")
    int hide(Long memberId, Long id, LocalDateTime now);
    Page<Notification> findByMemberIdOrderByCreatedAtDescIdDesc(Long memberId, Pageable pageable);

    long countByMemberIdAndReadFalse(Long memberId);

    @Modifying
    @Query("update Notification n set n.read = true, n.readAt = :now where n.memberId = :memberId and n.read = false and n.deletedAt is null and n.createdAt > :cutoff")
    int markAllRead(Long memberId, LocalDateTime now, LocalDateTime cutoff);

    @Modifying
    @Query("""
            update Notification n set n.read = true, n.readAt = :now
            where n.memberId = :memberId and n.read = false and n.id in :ids and n.deletedAt is null and n.createdAt > :cutoff
            """)
    int markRead(Long memberId, Collection<Long> ids, LocalDateTime now, LocalDateTime cutoff);
}
