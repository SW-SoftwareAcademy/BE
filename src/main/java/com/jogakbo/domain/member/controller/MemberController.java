package com.jogakbo.domain.member.controller;

import com.jogakbo.domain.artist.dto.response.FollowedArtistResponse;
import com.jogakbo.domain.artist.service.ArtistFollowService;
import com.jogakbo.domain.member.dto.request.MemberLocaleUpdateRequest;
import com.jogakbo.domain.member.dto.request.MemberProfileUpdateRequest;
import com.jogakbo.domain.member.dto.request.MemberWithdrawalRequest;
import com.jogakbo.domain.member.dto.response.MemberLocaleResponse;
import com.jogakbo.domain.member.dto.response.MemberMeResponse;
import com.jogakbo.domain.member.dto.response.MemberProfileResponse;
import com.jogakbo.domain.member.dto.response.MemberWithdrawalCheck;
import com.jogakbo.domain.member.service.MemberLocaleService;
import com.jogakbo.domain.member.service.MemberProfileService;
import com.jogakbo.domain.member.service.MemberWithdrawalService;
import com.jogakbo.domain.survey.dto.SurveyResponses;
import com.jogakbo.domain.survey.service.SurveyService;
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
import org.springframework.web.bind.annotation.PostMapping;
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
    private final MemberWithdrawalService memberWithdrawalService;
    private final ArtistFollowService artistFollowService;
    private final SurveyService surveys;

    @Operation(summary = "내 팔로잉 작가 목록 조회", description = """
            현재 로그인한 팬이 팔로우한 공개 작가를 페이지로 조회합니다.
            최근 소식 순으로 조회하며 게시물이 없는 작가는 팔로우 시각을 사용합니다.
            진행 중인 배 수와 기존 확인 시각 이후 새 게시물 여부를 반환합니다.
            확인 시각이 없으면 팔로우 시각 기준이며 이 조회는 확인 시각을 변경하지 않습니다.
            작가 게시물 첫 페이지 열람 시 본인의 새 소식 확인 시각이 갱신됩니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "팬 계정 필요")
    @GetMapping("/followings")
    public BaseResponse<PageResponse<FollowedArtistResponse>> listFollowings(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(artistFollowService.listFollowings(memberId, PageQuery.parse(page, size)));
    }

    @Operation(summary = "내 정보 조회",
            description = "현재 로그인한 팬의 프로필, 팔로잉 작가 수, 굿즈 제안·수요조사 응답 수, 지난 뱃표 수와 가장 가까운 결제 대기 뱃표를 조회합니다.")
    @GetMapping
    public BaseResponse<MemberMeResponse> getMe(@AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(memberProfileService.getMe(memberId));
    }

    @Operation(summary = "내 수요조사 응답 목록 조회", description = """
            본인의 수요조사 응답을 최근 제출·변경순으로 조회합니다. 취소한 응답은 제외합니다.
            OPEN 상태라도 closed가 true이면 응답을 바꿀 수 없습니다. 공동제작 전환 시 projectId를 반환합니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "팬 계정 필요")
    @GetMapping("/survey-responses")
    public BaseResponse<PageResponse<SurveyResponses.History>> surveyHistory(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0", example = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20", example = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(surveys.history(memberId, PageQuery.parse(page, size)));
    }

    @Operation(summary = "탈퇴 가능 여부 조회",
            description = "본인의 진행 중 뱃표 또는 저장된 USDC 잔액이 있으면 탈퇴할 수 없습니다.")
    @GetMapping("/withdrawal-check")
    public BaseResponse<MemberWithdrawalCheck> checkWithdrawal(@AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(memberWithdrawalService.check(memberId));
    }

    @Operation(summary = "회원 탈퇴", description = "본인 계정의 상태를 탈퇴로 전환하고 세션을 종료합니다.")
    @ApiResponse(responseCode = "409", description = "진행 중 뱃표 또는 USDC 잔액이 남아 있음")
    @ApiResponse(responseCode = "200", description = "회원 탈퇴 완료", useReturnTypeSchema = true)
    @PostMapping("/withdrawal")
    public BaseResponse<Void> withdraw(@AuthenticationPrincipal Long memberId,
                                       @Valid @RequestBody MemberWithdrawalRequest request) {
        memberWithdrawalService.withdraw(memberId);
        return BaseResponse.success(null);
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
