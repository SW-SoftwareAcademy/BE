package com.jogakbo.domain.project.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.project.entity.ProjectShare;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.project.repository.ProjectShareRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProjectShareService {
    private final MemberAccess members;
    private final ProjectRepository projects;
    private final ProjectShareRepository shares;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Result record(Long memberId, Long projectId, String key) {
        members.findUser(memberId);
        if (key == null || !key.matches("[A-Za-z0-9_-]{1,100}")) {
            throw new InvalidInputException("Idempotency-Key: 영문·숫자·밑줄·하이픈 1~100자가 필요합니다.");
        }
        projects.findLockedByIdAndStatusIn(projectId, ProjectStatus.VISIBLE_CONTENT)
                .orElseThrow(() -> new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND));
        if (!shares.existsByProjectIdAndMemberIdAndRequestKey(projectId, memberId, key)) {
            shares.save(new ProjectShare(projectId, memberId, key));
        }
        return new Result(projectId, shares.countByProjectId(projectId));
    }

    public record Result(Long projectId, long shareCount) {}
}
