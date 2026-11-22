package com.jogakbo.domain.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record GoogleSignupCancelRequest(@Schema(description = "Google 로그인 응답에서 받은 가입용 토큰") @NotBlank String signupToken) {}
