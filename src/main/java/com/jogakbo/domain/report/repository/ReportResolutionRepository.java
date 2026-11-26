package com.jogakbo.domain.report.repository;

import com.jogakbo.domain.report.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ReportResolutionRepository extends JpaRepository<ReportResolution, Long> {
    Optional<ReportResolution> findByActorIdAndFingerprint(Long actorId, String fingerprint);
    Optional<ReportResolution> findByActorIdAndKeyHash(Long actorId, String keyHash);
    List<ReportResolution> findByReportTargetIdOrderByCreatedAtDescIdDesc(Long reportTargetId);
    List<ReportResolution> findByArtistIdAndActionOrderByCreatedAtDescIdDesc(Long artistId, ReportAction action);
}
