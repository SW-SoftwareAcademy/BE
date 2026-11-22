package com.jogakbo.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record RefreshTokenRequest(@Schema(description = "로그인 또는 토큰 갱신 응답에서 받은 리프레시 토큰") @NotBlank String refreshToken) {}
