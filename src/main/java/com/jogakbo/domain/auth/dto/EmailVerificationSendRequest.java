package com.jogakbo.domain.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EmailVerificationSendRequest(
        @Schema(description = "인증 메일을 받을 이메일 주소") @NotBlank(message = "이메일은 필수입니다.")
        @Email(message = "이메일 형식이 올바르지 않습니다.")
        @Size(max = 254, message = "이메일은 254자 이하여야 합니다.")
        String email
) {
    public EmailVerificationSendRequest {
        if (email != null) email = email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
