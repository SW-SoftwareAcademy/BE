package com.jogakbo.domain.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jogakbo.domain.auth.dto.response.SessionResponse;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record GoogleLoginResponse(String status, SessionResponse session, String email,
                                  String signupToken, Long expiresInSeconds) {
    public static GoogleLoginResponse loggedIn(SessionResponse session) {
        return new GoogleLoginResponse("LOGIN_SUCCESS", session, null, null, null);
    }

    public static GoogleLoginResponse signupRequired(String email, String token) {
        return new GoogleLoginResponse("SIGNUP_REQUIRED", null, email, token, 600L);
    }
}
