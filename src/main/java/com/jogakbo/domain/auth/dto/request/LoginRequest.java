package com.jogakbo.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.util.Locale;

public record LoginRequest(
        @Schema(description = "가입한 이메일 주소") @NotBlank @Email @Size(max = 254) String email,
        @Schema(description = "계정 비밀번호") @NotBlank String password
) {
    public LoginRequest {
        if (email != null) email = email.trim().toLowerCase(Locale.ROOT);
    }
}
