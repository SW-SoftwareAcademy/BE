package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.ProjectInquiry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

public interface ProjectInquiryRepository extends Repository<ProjectInquiry, Long> {
    @EntityGraph(attributePaths = "writer")
    Page<ProjectInquiry> findByProjectIdOrderByCreatedAtDescIdDesc(Long projectId, Pageable pageable);

    long countByProjectId(Long projectId);
}
