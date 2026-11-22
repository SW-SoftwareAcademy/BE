package com.jogakbo.domain.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EmailVerificationConfirmRequest(
        @Schema(description = "인증 메일을 받은 이메일 주소") @NotBlank(message = "이메일은 필수입니다.")
        @Email(message = "이메일 형식이 올바르지 않습니다.")
        @Size(max = 254)
        String email,

        @Schema(description = "인증 메일에 적힌 코드") @NotBlank(message = "인증번호는 필수입니다.")
        @Pattern(regexp = "^\\d{6}$", message = "인증번호는 6자리 숫자여야 합니다.")
        String code
) {
    public EmailVerificationConfirmRequest {
        if (email != null) email = email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
