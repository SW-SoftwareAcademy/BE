package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.ProjectShippingPolicy;
import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface ProjectShippingPolicyRepository extends Repository<ProjectShippingPolicy, Long> {
    Optional<ProjectShippingPolicy> findFirstByOrderByVersionDesc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ProjectShippingPolicy p where p.id = :id")
    Optional<ProjectShippingPolicy> findLockedById(Long id);

    ProjectShippingPolicy saveAndFlush(ProjectShippingPolicy policy);
}
