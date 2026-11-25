package com.jogakbo.domain.report.repository;

import com.jogakbo.domain.report.entity.ModerationRefundWork;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ModerationRefundWorkRepository extends JpaRepository<ModerationRefundWork, Long> {
    boolean existsByProjectId(Long projectId);
    Optional<ModerationRefundWork> findByProjectId(Long projectId);
}
