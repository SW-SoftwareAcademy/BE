package com.jogakbo.domain.project.service;

import com.jogakbo.domain.project.dto.response.ProjectInquiryItem;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.exception.ProjectErrorCode;
import com.jogakbo.domain.project.repository.ProjectInquiryRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectInquiryQueryService {
    private final ProjectRepository projects;
    private final ProjectInquiryRepository inquiries;

    public PageResponse<ProjectInquiryItem> list(Long memberId, long projectId, Pageable pageable) {
        Project project = projects.findByIdAndStatusIn(projectId, ProjectStatus.VISIBLE_CONTENT)
                .orElseThrow(() -> new CustomException(ProjectErrorCode.PROJECT_NOT_FOUND));
        String artistName = project.getArtist().getArtistName();
        Long artistMemberId = project.getArtist().getMember().getId();
        return PageResponse.from(inquiries.findByProjectIdOrderByCreatedAtDescIdDesc(projectId, pageable)
                .map(inquiry -> ProjectInquiryItem.from(inquiry, memberId, artistMemberId, artistName)));
    }
}
