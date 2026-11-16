package com.jogakbo.domain.project.service;

import com.jogakbo.domain.project.dto.response.ProjectUpdatesResponse;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.domain.project.repository.ProjectUpdateRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectUpdateQueryService {
    private final ProjectRepository projects;
    private final ProjectUpdateRepository updates;

    public ProjectUpdatesResponse list(long projectId) {
        if (!projects.existsByIdAndStatusIn(projectId, ProjectStatus.VISIBLE_CONTENT)) {
            throw new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND);
        }
        return new ProjectUpdatesResponse(updates.findByProjectIdAndCountryCodeIsNullOrderByCreatedAtDescIdDesc(projectId)
                .stream().map(ProjectUpdatesResponse.Update::from).toList());
    }
}
