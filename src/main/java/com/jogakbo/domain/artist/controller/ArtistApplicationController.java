package com.jogakbo.domain.artist.controller;

import com.jogakbo.domain.artist.dto.request.ArtistApplicationRequest;
import com.jogakbo.domain.artist.dto.response.ArtistApplicationResponse;
import com.jogakbo.domain.artist.service.ArtistApplicationService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "ArtistApplication", description = "작가 신청")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/artist-applications")
public class ArtistApplicationController {
    private final ArtistApplicationService applications;

    @Operation(summary = "작가 신청", description = "팬 또는 예비 작가가 심사 자료와 작가 약관 동의를 제출합니다.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<ArtistApplicationResponse.Submitted> apply(@AuthenticationPrincipal Long memberId,
                                                                 @Valid @RequestBody ArtistApplicationRequest request) {
        return BaseResponse.success(applications.apply(memberId, request));
    }

    @Operation(summary = "내 작가 신청 조회", description = "본인 계정의 최신 작가 신청을 조회합니다.")
    @GetMapping("/me")
    public BaseResponse<ArtistApplicationResponse.Detail> mine(@AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(applications.myApplication(memberId));
    }

    @Operation(summary = "내 작가 신청 포트폴리오 열람")
    @GetMapping("/me/portfolio-files/{fileId}")
    public ResponseEntity<Resource> portfolio(@AuthenticationPrincipal Long memberId, @Parameter(description = "내 작가 신청에 첨부한 포트폴리오 파일 ID") @PathVariable Long fileId) {
        var file = applications.readOwnPortfolio(memberId, fileId);
        return ResponseEntity.ok().contentType(file.contentType()).contentLength(file.size())
                .cacheControl(CacheControl.noStore()).body(file.resource());
    }
}
