package com.jogakbo.domain.artist.controller;

import com.jogakbo.domain.artist.dto.request.ArtistApplicationDecision;
import com.jogakbo.domain.artist.dto.response.AdminArtistApplicationResponse;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.artist.service.AdminArtistApplicationQueries;
import com.jogakbo.domain.artist.service.ArtistApplicationReviewService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "AdminArtistApplication", description = "관리자 작가 신청 심사")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/artist-applications")
public class AdminArtistApplicationController {
    private final AdminArtistApplicationQueries queries;
    private final ArtistApplicationReviewService reviews;

    @Operation(summary = "작가 신청 심사 목록")
    @GetMapping
    public BaseResponse<AdminArtistApplicationResponse.Search> list(
            @AuthenticationPrincipal Long adminId,
            @Parameter(description = "검색할 활동명 또는 신청자 이메일")
            @RequestParam(defaultValue = "") String keyword,
            @Parameter(description = "조회할 작가 신청 심사 상태")
            @RequestParam(defaultValue = "PENDING") ArtistRequest.Status status,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.")
            @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수")
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(queries.list(adminId, keyword, status, PageQuery.parse(page, size)));
    }

    @Operation(summary = "작가 신청 심사 상세")
    @GetMapping("/{applicationId}")
    public BaseResponse<AdminArtistApplicationResponse.Detail> detail(
            @AuthenticationPrincipal Long adminId,
            @Parameter(description = "작가 신청 심사 목록의 신청 ID")
            @PathVariable Long applicationId) {
        return BaseResponse.success(queries.detail(adminId, applicationId));
    }

    @Operation(summary = "작가 신청 승인·반려")
    @PostMapping("/{applicationId}/decision")
    public BaseResponse<AdminArtistApplicationResponse.Reviewed> decide(
            @AuthenticationPrincipal Long adminId,
            @Parameter(description = "작가 신청 심사 목록의 신청 ID")
            @PathVariable Long applicationId,
            @Valid @RequestBody ArtistApplicationDecision request) {
        return BaseResponse.success(reviews.decide(adminId, applicationId, request));
    }

    @Operation(summary = "관리자 포트폴리오 임시 열람")
    @GetMapping("/{applicationId}/portfolio-files/{fileId}")
    public ResponseEntity<Resource> portfolio(
            @AuthenticationPrincipal Long adminId,
            @Parameter(description = "작가 신청 심사 목록의 신청 ID")
            @PathVariable Long applicationId,
            @Parameter(description = "포트폴리오 임시 열람 링크의 파일 ID")
            @PathVariable Long fileId,
            @Parameter(description = "임시 열람 링크의 페이지 번호")
            @RequestParam int page,
            @Parameter(description = "임시 열람 링크에서 받은 만료값")
            @RequestParam long expires,
            @Parameter(description = "임시 열람 링크에서 받은 서명")
            @RequestParam String signature) {
        var file = queries.portfolio(adminId, applicationId, fileId, page, expires, signature);
        var response = ResponseEntity.ok().contentType(file.contentType()).contentLength(file.size())
                .cacheControl(CacheControl.noStore());
        if (MediaType.APPLICATION_PDF.equals(file.contentType())) {
            response.header("Content-Disposition", "attachment");
        }
        return response.body(file.resource());
    }
}
