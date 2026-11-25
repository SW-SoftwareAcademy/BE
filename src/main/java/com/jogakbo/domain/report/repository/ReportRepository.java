package com.jogakbo.domain.report.repository;

import com.jogakbo.domain.report.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface ReportRepository extends JpaRepository<Report, Long> {
    boolean existsByTargetIdAndReporterIdAndStatus(Long targetId, Long memberId, Report.Status status);
    List<Report> findByTargetIdAndStatusOrderByCreatedAtAscIdAsc(Long targetId, Report.Status status);
    List<Report> findByTargetIdOrderByCreatedAtAscIdAsc(Long targetId);
    @Query("select count(r) from Report r where r.target.artistId = :artistId and r.status = PROCESSED")
    long countProcessed(Long artistId);
}
