package com.jogakbo.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.util.Locale;

public record PasswordResetMailRequest(@Schema(description = "비밀번호 재설정 메일을 받을 가입 이메일") @NotBlank @Email @Size(max = 254) String email) {
    public PasswordResetMailRequest {
        if (email != null) email = email.trim().toLowerCase(Locale.ROOT);
    }
}
