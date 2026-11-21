package com.jogakbo.domain.member.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MemberAddressCreateRequest(
        @NotBlank @Size(max = 30) @Schema(description = "배송지를 구분할 이름", example = "집") String name,
        @NotBlank @Size(max = 50) @Schema(description = "물건을 받을 사람의 이름", example = "one") String recipientName,
        @NotBlank @Size(max = 30) @Schema(description = "수취인에게 연락할 전화번호", example = "+82 10-1234-5678") String phoneNumber,
        @NotBlank @Pattern(regexp = "[A-Za-z]{2}") @Schema(description = "배송받을 국가의 두 글자 코드", example = "KR") String countryCode,
        @NotBlank @Size(max = 255) @Schema(description = "배송지 기본 주소", example = "서울시 종로구 세종대로 175") String address,
        @Size(max = 255) @Schema(description = "건물이나 동·호수 등 상세 주소", example = "3층") String addressDetail,
        @Schema(description = "기본 배송지로 지정하려면 true", example = "false") Boolean isDefault
) {}
