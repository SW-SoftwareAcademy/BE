package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.ProjectLike;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface ProjectLikeRepository extends Repository<ProjectLike, Long> {
    Optional<ProjectLike> findByMemberIdAndTargetTypeAndTargetId(Long memberId, String targetType, Long targetId);

    boolean existsByMemberIdAndTargetTypeAndTargetId(Long memberId, String targetType, Long targetId);

    ProjectLike save(ProjectLike like);

    void delete(ProjectLike like);
}
