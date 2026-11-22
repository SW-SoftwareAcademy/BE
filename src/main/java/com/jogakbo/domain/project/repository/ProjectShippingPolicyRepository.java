package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.ProjectShippingPolicy;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface ProjectShippingPolicyRepository extends Repository<ProjectShippingPolicy, Long> {
    Optional<ProjectShippingPolicy> findFirstByOrderByVersionDesc();

    ProjectShippingPolicy saveAndFlush(ProjectShippingPolicy policy);
}
