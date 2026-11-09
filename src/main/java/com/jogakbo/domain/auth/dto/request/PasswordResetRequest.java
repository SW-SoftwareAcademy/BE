package com.jogakbo.domain.auth.dto.request;

import jakarta.validation.constraints.*;

public record PasswordResetRequest(
        @NotBlank String token,
        @NotBlank @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$",
                message = "영문과 숫자를 포함한 8~64자 비밀번호가 필요합니다.") String password,
        @NotBlank String passwordConfirm
) {}

