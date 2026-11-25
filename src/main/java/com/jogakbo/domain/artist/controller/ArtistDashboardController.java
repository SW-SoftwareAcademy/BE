package com.jogakbo.domain.artist.controller;

import com.jogakbo.domain.artist.service.ArtistDashboardService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor
@Tag(name = "ArtistDashboard", description = "작가 홈")
public class ArtistDashboardController {
    private final ArtistDashboardService service;
    @GetMapping("/api/v1/artists/me/dashboard")
    @Operation(summary = "본인 작가 홈 할 일 조회")
    public BaseResponse<ArtistDashboardService.Dashboard> get(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(service.get(memberId));
    }
}
