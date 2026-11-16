package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.ProjectUpdate;
import org.springframework.data.repository.Repository;

import java.util.List;

public interface ProjectUpdateRepository extends Repository<ProjectUpdate, Long> {
    List<ProjectUpdate> findByProjectIdAndCountryCodeIsNullOrderByCreatedAtDescIdDesc(Long projectId);
}
