package com.jogakbo.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

public record PasswordResetRequest(
        @Schema(description = "비밀번호 재설정 메일 링크에서 받은 토큰") @NotBlank String token,
        @Schema(description = "영문과 숫자를 포함한 8~64자 새 비밀번호") @NotBlank @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                message = "영문과 숫자를 포함한 8~64자 비밀번호가 필요합니다.") String password,
        @Schema(description = "password와 같은 값") @NotBlank String passwordConfirm
) {}
