package com.jogakbo.domain.member.controller;

import com.jogakbo.domain.member.dto.request.MemberLocaleUpdateRequest;
import com.jogakbo.domain.member.dto.request.MemberProfileUpdateRequest;
import com.jogakbo.domain.member.dto.response.MemberLocaleResponse;
import com.jogakbo.domain.member.dto.response.MemberMeResponse;
import com.jogakbo.domain.member.dto.response.MemberProfileResponse;
import com.jogakbo.domain.member.service.MemberLocaleService;
import com.jogakbo.domain.member.service.MemberProfileService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Member", description = "회원")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/members/me")
public class MemberController {
    private final MemberProfileService memberProfileService;
    private final MemberLocaleService memberLocaleService;

    @Operation(summary = "내 정보 조회", description = "현재 로그인한 팬의 기본 프로필을 조회합니다.")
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

    @Operation(summary = "언어·표시 통화 변경", description = "언어와 표시 통화 설정을 저장합니다. 국가 변경은 탑승 상태 검증 연동 후 지원합니다.")
    @PatchMapping("/locale")
    public BaseResponse<MemberLocaleResponse> updateLocale(@AuthenticationPrincipal Long memberId,
                                                           @Valid @RequestBody MemberLocaleUpdateRequest request) {
        return BaseResponse.success(memberLocaleService.update(memberId, request));
    }
}
