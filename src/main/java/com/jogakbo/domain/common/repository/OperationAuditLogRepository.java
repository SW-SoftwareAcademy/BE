package com.jogakbo.domain.common.repository;

import com.jogakbo.domain.common.entity.OperationAuditLog;
import org.springframework.data.repository.Repository;

public interface OperationAuditLogRepository extends Repository<OperationAuditLog, Long> {
    OperationAuditLog save(OperationAuditLog log);
}
