package com.jogakbo.domain.common.repository;

import com.jogakbo.domain.common.entity.OperationAuditLog;
import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.Optional;

public interface OperationAuditLogRepository extends Repository<OperationAuditLog, Long> {
    OperationAuditLog save(OperationAuditLog log);

    Optional<OperationAuditLog> findById(Long id);

    @Query("""
            select a from OperationAuditLog a
            where a.occurredAt >= :from and a.occurredAt < :until
              and (:category is null or a.category = :category)
              and (:keyword is null or lower(a.targetTitle) like :keyword escape '!'
                   or lower(a.actorName) like :keyword escape '!')
            order by a.occurredAt desc, a.id desc
            """)
    Page<OperationAuditLog> search(String category, String keyword, LocalDateTime from, LocalDateTime until, Pageable pageable);
}
