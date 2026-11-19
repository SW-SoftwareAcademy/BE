package com.jogakbo.domain.artist.controller;

import com.jogakbo.domain.artist.dto.request.ArtistChangeDecision;
import com.jogakbo.domain.artist.dto.response.AdminArtistChangeResponse;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.domain.artist.service.AdminArtistChangeService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "AdminArtistChange", description = "관리자 작가 정보 변경 심사")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/artist-change-requests")
public class AdminArtistChangeController {
    private final AdminArtistChangeService changes;

    @Operation(summary = "작가 정보 변경 요청 목록")
    @GetMapping
    public BaseResponse<AdminArtistChangeResponse.Search> list(
            @AuthenticationPrincipal Long adminId, @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "PENDING") ArtistRequest.Status status,
            @RequestParam(defaultValue = "0") String page, @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(changes.list(adminId, keyword, status, PageQuery.parse(page, size)));
    }

    @Operation(summary = "작가 정보 변경 요청 상세")
    @GetMapping("/{requestId}")
    public BaseResponse<AdminArtistChangeResponse.Detail> detail(@AuthenticationPrincipal Long adminId,
                                                                  @PathVariable Long requestId) {
        return BaseResponse.success(changes.detail(adminId, requestId));
    }

    @Operation(summary = "작가 정보 변경 승인·반려")
    @PostMapping("/{requestId}/decision")
    public BaseResponse<AdminArtistChangeResponse.Reviewed> decide(@AuthenticationPrincipal Long adminId,
            @PathVariable Long requestId, @Valid @RequestBody ArtistChangeDecision input) {
        return BaseResponse.success(changes.decide(adminId, requestId, input));
    }
}
