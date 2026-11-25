package com.jogakbo.domain.report.repository;

import com.jogakbo.domain.report.entity.ReportResolutionKey;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ReportResolutionKeyRepository extends JpaRepository<ReportResolutionKey, Long> {
    Optional<ReportResolutionKey> findByActorIdAndKeyHash(Long actorId, String keyHash);
}
