package com.jogakbo.domain.auth.dto.request;

import jakarta.validation.constraints.*;
import java.util.Locale;

public record PasswordResetMailRequest(@NotBlank @Email @Size(max = 254) String email) {
    public PasswordResetMailRequest {
        if (email != null) email = email.trim().toLowerCase(Locale.ROOT);
    }
}

