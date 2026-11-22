package com.jogakbo.domain.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record GoogleLoginRequest(
        @Schema(description = "Google 로그인에서 받은 ID 토큰") @NotBlank(message = "Google ID 토큰은 필수입니다.")
        String credential
) {
}
