package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.response.StudioProjectResponse;
import com.jogakbo.domain.project.service.ProjectStudioQuery;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin")
public class AdminProjectStudioController {
    private final ProjectStudioQuery studio;

    @GetMapping("/studio-items")
    public BaseResponse<StudioProjectResponse.Search> list(
            @AuthenticationPrincipal Long memberId, @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "ALL") ProjectStudioQuery.State displayState,
            @RequestParam(defaultValue = "false") boolean onlyAttention,
            @RequestParam(defaultValue = "0") String page, @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(studio.adminList(memberId, keyword, displayState, onlyAttention, PageQuery.parse(page, size)));
    }

    @GetMapping("/projects/{projectId}")
    public BaseResponse<StudioProjectResponse.Detail> detail(@AuthenticationPrincipal Long memberId, @PathVariable Long projectId) {
        return BaseResponse.success(studio.adminDetail(memberId, projectId));
    }
}
