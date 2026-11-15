package com.jogakbo.domain.member.controller;

import com.jogakbo.domain.member.dto.response.MemberAddressesResponse;
import com.jogakbo.domain.member.service.MemberAddressService;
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
@RequestMapping("/api/v1/members/me/addresses")
public class MemberAddressController {
    private final MemberAddressService memberAddressService;

    @Operation(summary = "배송지 목록 조회", description = "기본 배송지를 먼저 표시하고 나머지는 등록 순서로 조회합니다.")
    @GetMapping
    public BaseResponse<MemberAddressesResponse> list(@AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(memberAddressService.list(memberId));
    }
}
