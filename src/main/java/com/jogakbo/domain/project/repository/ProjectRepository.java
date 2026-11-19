package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.Optional;
import java.util.List;
import java.time.LocalDateTime;

public interface ProjectRepository extends Repository<Project, Long>, JpaSpecificationExecutor<Project> {
    long count();

    Project save(Project project);

    Optional<Project> findByArtistIdAndRegistrationKey(Long artistId, String registrationKey);

    @EntityGraph(attributePaths = "artist")
    Optional<Project> findById(Long id);

    @EntityGraph(attributePaths = "artist")
    Optional<Project> findByIdAndArtistId(Long id, Long artistId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Project p where p.id = :id and p.artist.id = :artistId")
    Optional<Project> findLockedByIdAndArtistId(Long id, Long artistId);

    @EntityGraph(attributePaths = "artist")
    @Query("""
            select p from Project p
            where p.status in :statuses
                and (:countryCode is null or exists (
                    select 1 from ProjectCountry c where c.projectId = p.id and c.countryCode = :countryCode))
            order by p.fundingEndAt asc, p.id desc
            """)
    Page<Project> findPublicProjects(Collection<ProjectStatus> statuses, String countryCode, Pageable pageable);

    @EntityGraph(attributePaths = "artist")
    Optional<Project> findByIdAndStatusIn(Long id, Collection<ProjectStatus> statuses);

    @Query("""
            select p.id from Project p where p.id > :afterId
                and ((p.status = com.jogakbo.domain.project.entity.ProjectStatus.RECRUITING and p.fundingEndAt <= :now)
                    or (p.status = com.jogakbo.domain.project.entity.ProjectStatus.PAYMENT
                        and p.paymentCompletedAt is null))
                order by p.id
            """)
    List<Long> findLifecycleCandidates(long afterId, LocalDateTime now, Pageable pageable);

    boolean existsByIdAndStatusIn(Long id, Collection<ProjectStatus> statuses);

    long countByArtistIdAndStatusIn(Long artistId, Collection<ProjectStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Project p where p.id = :id and p.status in :statuses")
    Optional<Project> findLockedByIdAndStatusIn(Long id, Collection<ProjectStatus> statuses);
}
