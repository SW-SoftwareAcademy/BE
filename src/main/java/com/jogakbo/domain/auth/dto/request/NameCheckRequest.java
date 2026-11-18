package com.jogakbo.domain.auth.dto.request;

import com.jogakbo.domain.member.entity.MemberType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record NameCheckRequest(
        @Schema(description = "가입 유형", example = "FAN") @NotNull MemberType memberType,
        @Schema(description = "닉네임 또는 활동명", example = "one") @NotBlank String name
) {}
