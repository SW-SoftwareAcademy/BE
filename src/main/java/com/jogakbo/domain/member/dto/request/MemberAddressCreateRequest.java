package com.jogakbo.domain.member.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MemberAddressCreateRequest(
        @NotBlank @Size(max = 30) @Schema(example = "집") String name,
        @NotBlank @Size(max = 50) @Schema(example = "one") String recipientName,
        @NotBlank @Size(max = 30) @Schema(example = "+82 10-1234-5678") String phoneNumber,
        @NotBlank @Pattern(regexp = "[A-Za-z]{2}") @Schema(example = "KR") String countryCode,
        @NotBlank @Size(max = 255) @Schema(example = "서울시 종로구 세종대로 175") String address,
        @Size(max = 255) @Schema(example = "3층") String addressDetail,
        @Schema(example = "false") Boolean isDefault
) {}
