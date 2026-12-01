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
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/projects")
@Tag(name = "ProjectInquiry", description = "팬 공동제작 문의")
public class ProjectInquiryController {
    private final ProjectInquiryService inquiries;

    @PostMapping("/{projectId}/inquiries")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "작가에게 문의 작성")
    public BaseResponse<ProjectInquiryResponses.Created> create(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @PathVariable @Positive Long projectId,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody ProjectInquiryRequests.Create request) {
        return BaseResponse.success(inquiries.create(memberId, projectId, key, request));
    }

    @GetMapping("/inquiries/me")
    @Operation(summary = "내 작가 문의 목록")
    public BaseResponse<ProjectInquiryResponses.Page> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return BaseResponse.success(inquiries.listMine(memberId, status, page, size));
    }

    @GetMapping("/inquiries/{inquiryId}")
    @Operation(summary = "내 작가 문의·답변 상세")
    public BaseResponse<ProjectInquiryResponses.Detail> detail(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @PathVariable @Positive Long inquiryId) {
        return BaseResponse.success(inquiries.detailMine(memberId, inquiryId));
    }
}
