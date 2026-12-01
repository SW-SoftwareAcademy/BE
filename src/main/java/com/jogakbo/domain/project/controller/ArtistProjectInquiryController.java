package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ProjectInquiryRequests;
import com.jogakbo.domain.project.dto.response.ProjectInquiryResponses;
import com.jogakbo.domain.project.service.ProjectInquiryService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/artists/me/inquiries")
@Tag(name = "ArtistProjectInquiry", description = "작가가 받은 공동제작 문의")
public class ArtistProjectInquiryController {
    private final ProjectInquiryService inquiries;

    @GetMapping
    @Operation(summary = "받은 문의 목록")
    public BaseResponse<ProjectInquiryResponses.ArtistPage> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestParam(defaultValue = "WAITING") String status,
            @RequestParam(required = false) Long projectId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return BaseResponse.success(inquiries.listArtist(memberId, status, projectId, page, size));
    }

    @GetMapping("/{inquiryId}")
    @Operation(summary = "받은 문의 상세")
    public BaseResponse<ProjectInquiryResponses.ArtistDetail> detail(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @PathVariable @Positive Long inquiryId) {
        return BaseResponse.success(inquiries.detailArtist(memberId, inquiryId));
    }

    @PostMapping("/{inquiryId}/answer")
    @Operation(summary = "작가 문의 답변")
    public BaseResponse<ProjectInquiryResponses.Answered> answer(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @PathVariable @Positive Long inquiryId,
            @Valid @RequestBody ProjectInquiryRequests.Answer request) {
        return BaseResponse.success(inquiries.answer(memberId, inquiryId, request));
    }
}
