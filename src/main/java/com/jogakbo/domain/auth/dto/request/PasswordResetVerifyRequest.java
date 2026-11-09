package com.jogakbo.domain.auth.dto.request;

import jakarta.validation.constraints.NotBlank;

public record PasswordResetVerifyRequest(@NotBlank String token) {}

