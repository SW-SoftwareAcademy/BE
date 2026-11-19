package com.jogakbo.domain.member.controller;

import com.jogakbo.domain.artist.dto.response.FollowedArtistResponse;
import com.jogakbo.domain.artist.service.ArtistFollowService;
import com.jogakbo.domain.member.dto.request.MemberLocaleUpdateRequest;
import com.jogakbo.domain.member.dto.request.MemberProfileUpdateRequest;
import com.jogakbo.domain.member.dto.response.MemberLocaleResponse;
import com.jogakbo.domain.member.dto.response.MemberMeResponse;
import com.jogakbo.domain.member.dto.response.MemberProfileResponse;
import com.jogakbo.domain.member.service.MemberLocaleService;
import com.jogakbo.domain.member.service.MemberProfileService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import com.jogakbo.global.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Member", description = "회원")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/members/me")
public class MemberController {
    private final MemberProfileService memberProfileService;
    private final MemberLocaleService memberLocaleService;
    private final ArtistFollowService artistFollowService;

    @Operation(summary = "내 팔로잉 작가 목록 조회", description = """
            현재 로그인한 팬이 팔로우한 공개 작가를 페이지로 조회합니다.
            게시물 연동 전에는 최근 팔로우 순으로 조회하며, 새 글 표시는 false를 반환합니다.
            진행 중인 배 수는 공동제작 연동 전까지 0을 반환합니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "팬 계정 필요")
    @GetMapping("/followings")
    public BaseResponse<PageResponse<FollowedArtistResponse>> listFollowings(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(artistFollowService.listFollowings(memberId, PageQuery.parse(page, size)));
    }

    @Operation(summary = "내 정보 조회",
            description = "현재 로그인한 팬의 프로필, 팔로잉 작가 수, 지난 뱃표 수, 가장 가까운 결제 대기 뱃표를 조회합니다.")
    @GetMapping
    public BaseResponse<MemberMeResponse> getMe(@AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(memberProfileService.getMe(memberId));
    }

    @Operation(summary = "프로필 수정", description = "닉네임과 연령대를 수정하거나 업로드한 사진 ID를 연결합니다.")
    @PatchMapping
    public BaseResponse<MemberProfileResponse> updateProfile(@AuthenticationPrincipal Long memberId,
                                                             @RequestBody MemberProfileUpdateRequest request) {
        return BaseResponse.success(memberProfileService.updateProfile(memberId, request));
    }

    @Operation(summary = "국가·언어·표시 통화 변경", description = "국가·언어·표시 통화를 저장합니다. 대기 탑승부터 발송 후 수령 완료 전까지 국가를 바꿀 수 없습니다.")
    @PatchMapping("/locale")
    public BaseResponse<MemberLocaleResponse> updateLocale(@AuthenticationPrincipal Long memberId,
                                                           @Valid @RequestBody MemberLocaleUpdateRequest request) {
        return BaseResponse.success(memberLocaleService.update(memberId, request));
    }
}
