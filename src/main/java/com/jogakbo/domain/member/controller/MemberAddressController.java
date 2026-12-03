package com.jogakbo.domain.member.controller;

import com.jogakbo.domain.member.dto.request.MemberAddressCreateRequest;
import com.jogakbo.domain.member.dto.request.MemberAddressUpdateRequest;
import com.jogakbo.domain.member.dto.response.MemberAddressResponse;
import com.jogakbo.domain.member.dto.response.MemberAddressesResponse;
import com.jogakbo.domain.member.service.MemberAddressService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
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

    @Operation(summary = "배송지 수정", description = "내 배송지를 수정합니다. isDefault=false로 기본 배송지를 해제할 수 있고 기본 배송지가 없어도 됩니다. 삭제한 배송지는 수정할 수 없습니다.")
    @PatchMapping("/{addressId}")
    public BaseResponse<MemberAddressResponse> edit(@AuthenticationPrincipal Long memberId,
                                                     @Parameter(description = "내 배송지 목록에 있는 배송지 ID", schema = @Schema(type = "integer", format = "int64"))
                                                     @PathVariable String addressId,
                                                     @Valid @RequestBody MemberAddressUpdateRequest request) {
        return BaseResponse.success(memberAddressService.edit(memberId, parseAddressId(addressId), request));
    }

    @Operation(summary = "배송지 삭제", description = "본인 배송지를 목록에서 숨깁니다. 미존재·타인·이미 삭제한 배송지는 404. 기본 배송지를 지워도 다른 배송지를 자동 지정하지 않습니다. 기존 뱃표의 주소 참조와 원문은 보존합니다.")
    @DeleteMapping("/{addressId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Long memberId, @PathVariable String addressId) {
        memberAddressService.delete(memberId, parseAddressId(addressId));
    }

    private long parseAddressId(String addressId) {
        try {
            long id = Long.parseLong(addressId);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException exception) {
            throw new InvalidInputException("addressId: 양의 정수를 입력해 주세요.");
        }
        throw new InvalidInputException("addressId: 양의 정수를 입력해 주세요.");
    }
}
