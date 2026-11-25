package com.jogakbo.domain.notification.repository;

import com.jogakbo.domain.notification.entity.OperationEmail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OperationEmailRepository extends JpaRepository<OperationEmail, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from OperationEmail e where e.id = :id")
    Optional<OperationEmail> findLockedById(Long id);

    Optional<OperationEmail> findFirstByPurposeAndSourceIdOrderByIdAsc(String purpose, Long sourceId);

    @Query("""
            select e.id from OperationEmail e
            where e.attempts < :maxAttempts and (e.status = com.jogakbo.domain.notification.entity.OperationEmail.Status.FAILED
                or (e.status = com.jogakbo.domain.notification.entity.OperationEmail.Status.QUEUED and e.createdAt < :staleBefore))
            order by e.id
            """)
    List<Long> findRetryable(int maxAttempts, LocalDateTime staleBefore, org.springframework.data.domain.Pageable page);
}
