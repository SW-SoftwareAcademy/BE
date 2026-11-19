package com.jogakbo.domain.artist.controller;

import com.jogakbo.domain.artist.dto.response.AdminArtistApplicationResponse;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.artist.service.AdminArtistApplicationQueries;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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

    @Operation(summary = "작가 신청 심사 목록")
    @GetMapping
    public BaseResponse<AdminArtistApplicationResponse.Search> list(
            @AuthenticationPrincipal Long adminId, @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "PENDING") ArtistRequest.Status status,
            @RequestParam(defaultValue = "0") String page, @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(queries.list(adminId, keyword, status, PageQuery.parse(page, size)));
    }

    @Operation(summary = "작가 신청 심사 상세")
    @GetMapping("/{applicationId}")
    public BaseResponse<AdminArtistApplicationResponse.Detail> detail(
            @AuthenticationPrincipal Long adminId, @PathVariable Long applicationId) {
        return BaseResponse.success(queries.detail(adminId, applicationId));
    }

    @Operation(summary = "관리자 포트폴리오 임시 열람")
    @GetMapping("/{applicationId}/portfolio-files/{fileId}")
    public ResponseEntity<Resource> portfolio(@AuthenticationPrincipal Long adminId, @PathVariable Long applicationId,
                                              @PathVariable Long fileId, @RequestParam int page,
                                              @RequestParam long expires, @RequestParam String signature) {
        var file = queries.portfolio(adminId, applicationId, fileId, page, expires, signature);
        var response = ResponseEntity.ok().contentType(file.contentType()).contentLength(file.size())
                .cacheControl(CacheControl.noStore());
        if (MediaType.APPLICATION_PDF.equals(file.contentType())) {
            response.header("Content-Disposition", "attachment");
        }
        return response.body(file.resource());
    }
}
