package com.jogakbo.domain.goodsanalysis.repository;

import com.jogakbo.domain.goodsanalysis.entity.GoodsAnalysis;
import com.jogakbo.domain.goodsanalysis.entity.GoodsAnalysisStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface GoodsAnalysisRepository extends JpaRepository<GoodsAnalysis, Long> {
    Optional<GoodsAnalysis> findByIdAndArtistId(Long id, Long artistId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from GoodsAnalysis a where a.id = :id and a.artistId = :artistId")
    Optional<GoodsAnalysis> findLockedByIdAndArtistId(Long id, Long artistId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from GoodsAnalysis a where a.id = :id")
    Optional<GoodsAnalysis> findLockedById(Long id);

    @Query("select a from GoodsAnalysis a where a.artistId = :artistId and (:status is null or a.status = :status)")
    Page<GoodsAnalysis> findOwn(Long artistId, GoodsAnalysisStatus status, Pageable page);

    @Query("select a.status as status, count(a) as count from GoodsAnalysis a where a.artistId = :artistId group by a.status")
    List<StatusCount> countByStatus(Long artistId);

    @Query("select a.id from GoodsAnalysis a where a.status = com.jogakbo.domain.goodsanalysis.entity.GoodsAnalysisStatus.ANALYZING"
            + " and a.analysisStartedAt < :before order by a.id")
    List<Long> findStaleAnalyzing(LocalDateTime before, Pageable page);

    /** A18 similarProjects 기본값(DEC-043). 같은 굿즈 종류, 결과가 나온 상태, 최근 등록순. */
    @Query("select p from Project p join fetch p.artist where p.goodsType = :goodsType and p.status in :statuses order by p.id desc")
    List<Project> findSimilarProjects(String goodsType, Collection<ProjectStatus> statuses, Pageable page);

    interface StatusCount {
        GoodsAnalysisStatus getStatus();
        long getCount();
    }
}
