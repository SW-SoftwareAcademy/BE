package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.ProjectCountry;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;

public interface ProjectCountryRepository extends Repository<ProjectCountry, Long> {
    List<ProjectCountry> findAllByProjectIdOrderByCountryCode(Long projectId);

    @Query("""
            select c.projectId as projectId, sum(c.participantCount) as participantCount
            from ProjectCountry c where c.projectId in :projectIds group by c.projectId
            """)
    List<ParticipantTotal> findParticipantTotals(Collection<Long> projectIds);

    interface ParticipantTotal {
        Long getProjectId();
        Long getParticipantCount();
    }
}
