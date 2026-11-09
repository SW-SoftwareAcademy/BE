package com.jogakbo.domain.auth.dto.request;

import com.jogakbo.domain.member.entity.MemberType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record NameCheckRequest(
        @Schema(description = "가입 유형: FAN 또는 ARTIST") @NotNull MemberType memberType,
        @Schema(description = "중복 확인할 닉네임 또는 활동명") @NotBlank String name
) {}
