package com.jogakbo.domain.artist.controller;

import com.jogakbo.domain.artist.dto.request.ArtistArrivalAlertRequest;
import com.jogakbo.domain.artist.dto.response.ArtistArrivalAlertResponse;
import com.jogakbo.domain.artist.service.ArtistArrivalAlertService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Artist", description = "작가")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/artists/arrival-alerts")
public class ArtistArrivalAlertController {
    private final ArtistArrivalAlertService alerts;

    @Operation(summary = "작가 입점 알림 현황 조회", description = "검색어별 대기 인원과 로그인한 팬의 신청 여부를 확인합니다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 검색어")
    @GetMapping
    public BaseResponse<ArtistArrivalAlertResponse> getStatus(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "앞뒤 공백을 제외한 1~30자 검색어", example = "달토끼 작가")
            @RequestParam String keyword) {
        return BaseResponse.success(alerts.getStatus(memberId, keyword));
    }

    @Operation(summary = "작가 입점 알림 신청", description = """
            로그인한 팬의 검색어별 입점 알림 신청을 저장합니다. 같은 검색어로 다시 보내도 신청 수는 늘지 않습니다.
            작가 승인 시의 검색어 매칭과 알림 발송은 이후 연결합니다.
            """)
    @ApiResponse(responseCode = "200", description = "신청 상태 반환")
    @ApiResponse(responseCode = "400", description = "잘못된 검색어")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "팬 계정 필요")
    @PostMapping
    public BaseResponse<ArtistArrivalAlertResponse> request(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestBody ArtistArrivalAlertRequest request) {
        return BaseResponse.success(alerts.request(memberId, request.keywordValue()));
    }
}
