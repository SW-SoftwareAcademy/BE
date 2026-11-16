package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.Optional;

public interface ProjectRepository extends Repository<Project, Long> {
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
}
