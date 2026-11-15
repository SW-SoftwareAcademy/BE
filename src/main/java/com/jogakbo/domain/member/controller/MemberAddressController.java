package com.jogakbo.domain.member.controller;

import com.jogakbo.domain.member.dto.request.MemberAddressCreateRequest;
import com.jogakbo.domain.member.dto.response.MemberAddressResponse;
import com.jogakbo.domain.member.dto.response.MemberAddressesResponse;
import com.jogakbo.domain.member.service.MemberAddressService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    @Operation(summary = "배송지 추가", description = "첫 배송지는 기본 배송지로 저장합니다. 이후 isDefault로 기본 배송지를 바꿀 수 있습니다.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<MemberAddressResponse> create(@AuthenticationPrincipal Long memberId,
                                                       @Valid @RequestBody MemberAddressCreateRequest request) {
        return BaseResponse.success(memberAddressService.create(memberId, request));
    }
}
