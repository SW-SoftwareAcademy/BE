package com.jogakbo.domain.member.controller;

import com.jogakbo.domain.member.dto.response.MemberMeResponse;
import com.jogakbo.domain.member.service.MemberProfileService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Member", description = "회원")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/members/me")
public class MemberController {
    private final MemberProfileService memberProfileService;

    @Operation(summary = "내 정보 조회", description = "현재 로그인한 팬의 기본 프로필을 조회합니다.")
    @GetMapping
    public BaseResponse<MemberMeResponse> getMe(@AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(memberProfileService.getMe(memberId));
    }
}
