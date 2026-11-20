package com.jogakbo.domain.project.repository;

import com.jogakbo.domain.project.entity.ProjectLike;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;

public interface ProjectLikeRepository extends Repository<ProjectLike, Long> {
    Optional<ProjectLike> findByMemberIdAndTargetTypeAndTargetId(Long memberId, String targetType, Long targetId);

    boolean existsByMemberIdAndTargetTypeAndTargetId(Long memberId, String targetType, Long targetId);

    @Query("select l.targetId from ProjectLike l where l.memberId = :memberId and l.targetType = :targetType and l.targetId in :targetIds")
    Set<Long> findLikedTargetIds(Long memberId, String targetType, Collection<Long> targetIds);

    ProjectLike save(ProjectLike like);

    void delete(ProjectLike like);
}
