package com.jogakbo.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Locale;

public record EmailCheckRequest(
        @Schema(description = "중복 확인할 이메일")
        @NotBlank @Email @Size(max = 254) String email
) {
    public EmailCheckRequest {
        if (email != null) email = email.trim().toLowerCase(Locale.ROOT);
    }
}
