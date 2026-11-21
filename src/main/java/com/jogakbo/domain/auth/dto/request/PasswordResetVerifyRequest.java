package com.jogakbo.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record PasswordResetVerifyRequest(@Schema(description = "비밀번호 재설정 메일 링크에서 받은 토큰") @NotBlank String token) {}
