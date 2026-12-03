package com.jogakbo.domain.project.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.project.dto.response.ProjectLikeResponse;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectLike;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectLikeRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ProjectLikeService {
    private final ProjectRepository projects;
    private final ProjectLikeRepository likes;
    private final MemberAccess memberAccess;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProjectLikeResponse changeLike(Long memberId, long projectId, boolean liked) {
        memberAccess.findUser(memberId);
        Project project = projects.findLockedByIdAndStatusIn(projectId, ProjectStatus.VISIBLE_CONTENT)
                .orElseThrow(() -> new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND));

        // 프로젝트 잠금을 얻은 후 직전 요청이 커밋한 관계를 조회합니다.
        Optional<ProjectLike> existing = likes.findByMemberIdAndTargetTypeAndTargetId(
                memberId, ProjectLike.TARGET_TYPE, projectId);
        if (liked && existing.isEmpty()) {
            likes.save(new ProjectLike(memberId, projectId));
            project.incrementLikeCount();
        }
        if (!liked && existing.isPresent()) {
            likes.delete(existing.get());
            project.decrementLikeCount();
        }
        return new ProjectLikeResponse(projectId, liked, project.getLikeCount());
    }
}
