package com.jogakbo.domain.report.repository;

import com.jogakbo.domain.report.entity.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ReportTargetRepository extends JpaRepository<ReportTarget, Long> {
    Optional<ReportTarget> findByTargetTypeAndTargetId(ReportTargetType type, Long id);
    List<ReportTarget> findAllByArtistId(Long artistId);
    String FILTER = """
            from Report r join r.target t join Artist a on a.id = t.artistId
            left join Project p on t.targetType = com.jogakbo.domain.report.entity.ReportTargetType.PROJECT and p.id = t.targetId
            where r.status = :status and (:type is null or t.targetType = :type)
            and (:keyword = '' or locate(:keyword, lower(coalesce(p.title, t.title))) > 0
                 or locate(:keyword, lower(a.artistName)) > 0)
            """;
    String MULTI_FILTER = """
            from Report r join r.target t join Artist a on a.id = t.artistId
            left join Project p on t.targetType = com.jogakbo.domain.report.entity.ReportTargetType.PROJECT and p.id = t.targetId
            where r.status = :status and (:allTypes = true or t.targetType in :types)
            and (:keyword = '' or locate(:keyword, lower(coalesce(p.title, t.title))) > 0
                 or locate(:keyword, lower(a.artistName)) > 0)
            """;
    @Query(value = "select t as target, count(r) as total, min(r.createdAt) as oldest " + MULTI_FILTER
            + " group by t order by min(r.createdAt), t.id", countQuery = "select count(distinct t.id) " + MULTI_FILTER)
    Page<Group> search(Report.Status status, boolean allTypes, List<ReportTargetType> types, String keyword, Pageable page);
    @Query("select t.targetType as type, count(distinct t.id) as total " + FILTER + " group by t.targetType")
    List<Count> counts(Report.Status status, ReportTargetType type, String keyword);
    interface Group { ReportTarget getTarget(); long getTotal(); LocalDateTime getOldest(); }
    interface Count { ReportTargetType getType(); long getTotal(); }
}
