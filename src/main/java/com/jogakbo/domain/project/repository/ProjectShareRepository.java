package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.ProjectShare;
import org.springframework.data.repository.Repository;

public interface ProjectShareRepository extends Repository<ProjectShare, Long> {
    ProjectShare save(ProjectShare share);
    boolean existsByProjectIdAndMemberIdAndRequestKey(Long projectId, Long memberId, String requestKey);
    long countByProjectId(Long projectId);
}
