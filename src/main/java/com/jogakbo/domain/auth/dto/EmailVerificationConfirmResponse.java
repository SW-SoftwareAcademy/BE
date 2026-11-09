package com.jogakbo.domain.auth.dto;

public record EmailVerificationConfirmResponse(String email, boolean verified,
                                                String verificationToken, long expiresInSeconds) {}
