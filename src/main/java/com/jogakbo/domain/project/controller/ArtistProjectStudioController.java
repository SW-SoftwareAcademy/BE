package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ProjectRegistration;
import com.jogakbo.domain.project.dto.response.StudioProjectResponse;
import com.jogakbo.domain.project.service.ProjectStudioQuery;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import com.jogakbo.global.common.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/artists/me")
public class ArtistProjectStudioController {
    private final ProjectStudioQuery studio;

    @GetMapping("/studio-items")
    public BaseResponse<StudioProjectResponse.Search> list(
            @AuthenticationPrincipal Long memberId, @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "ALL") ProjectStudioQuery.State displayState,
            @RequestParam(required = false) ProjectRegistration.GoodsType goodsType,
            @RequestParam(defaultValue = "LATEST") String sort,
            @RequestParam(defaultValue = "0") String page, @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(studio.ownList(memberId, keyword, displayState, goodsType, sort, PageQuery.parse(page, size)));
    }

    @GetMapping("/projects/{projectId}")
    public BaseResponse<StudioProjectResponse.Detail> detail(@AuthenticationPrincipal Long memberId, @PathVariable Long projectId) {
        return BaseResponse.success(studio.ownDetail(memberId, projectId));
    }

    @GetMapping("/projects/{projectId}/participations")
    public BaseResponse<PageResponse<StudioProjectResponse.Participant>> participants(
            @AuthenticationPrincipal Long memberId, @PathVariable Long projectId,
            @RequestParam(defaultValue = "ALL") ProjectStudioQuery.PaymentFilter paymentFilter,
            @RequestParam(defaultValue = "0") String page, @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(studio.participants(memberId, projectId, paymentFilter, PageQuery.parse(page, size)));
    }
}
