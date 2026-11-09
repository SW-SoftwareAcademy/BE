package com.jogakbo.domain.auth.controller;

import com.jogakbo.domain.auth.dto.EmailVerificationConfirmRequest;
import com.jogakbo.domain.auth.dto.EmailVerificationConfirmResponse;
import com.jogakbo.domain.auth.dto.EmailVerificationSendRequest;
import com.jogakbo.domain.auth.dto.EmailVerificationSendResponse;
import com.jogakbo.domain.auth.dto.GoogleLoginRequest;
import com.jogakbo.domain.auth.dto.GoogleLoginResponse;
import com.jogakbo.domain.auth.dto.SignUpRequest;
import com.jogakbo.domain.auth.service.AuthService;
import com.jogakbo.domain.auth.service.EmailVerificationService;
import com.jogakbo.domain.auth.service.GoogleAuthService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.domain.auth.dto.request.LoginRequest;
import com.jogakbo.domain.auth.dto.request.RefreshTokenRequest;
import com.jogakbo.domain.auth.dto.response.SessionResponse;
import com.jogakbo.domain.auth.service.LoginService;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.auth.dto.request.GoogleSignupRequest;
import com.jogakbo.domain.auth.dto.request.GoogleSignupCancelRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final EmailVerificationService emailVerificationService;
    private final GoogleAuthService googleAuthService;
    private final LoginService loginService;
    private final SessionService sessionService;

    @PostMapping("/login")
    public BaseResponse<SessionResponse> login(@Valid @RequestBody LoginRequest request) {
        return BaseResponse.success(loginService.login(request, false));
    }

    @PostMapping("/admin/login")
    public BaseResponse<SessionResponse> adminLogin(@Valid @RequestBody LoginRequest request) {
        return BaseResponse.success(loginService.login(request, true));
    }

    @PostMapping("/tokens/refresh")
    public BaseResponse<SessionResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return BaseResponse.success(sessionService.refresh(request.refreshToken()));
    }

    @PostMapping("/logout")
    public BaseResponse<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
        sessionService.logout(request.refreshToken());
        return BaseResponse.success(null);
    }

    @PostMapping("/google")
    public BaseResponse<GoogleLoginResponse> googleLogin(
            @Valid @RequestBody GoogleLoginRequest request
    ) {
        return BaseResponse.success(googleAuthService.login(request));
    }

    @PostMapping("/google/signup")
    public ResponseEntity<BaseResponse<SessionResponse>> googleSignup(@Valid @RequestBody GoogleSignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(BaseResponse.success(
                "AUTH_SIGNUP_SUCCESS", "회원가입이 완료되었습니다.", googleAuthService.completeSignup(request)));
    }

    @PostMapping("/google/signup/cancel")
    public BaseResponse<Void> cancelGoogleSignup(@Valid @RequestBody GoogleSignupCancelRequest request) {
        googleAuthService.cancelSignup(request.signupToken());
        return BaseResponse.success(null);
    }

    @PostMapping("/email-verifications")
    public BaseResponse<EmailVerificationSendResponse> sendEmailVerification(
            @Valid @RequestBody EmailVerificationSendRequest request
    ) {
        return BaseResponse.success(emailVerificationService.sendCode(request));
    }

    @PostMapping("/email-verifications/confirm")
    public BaseResponse<EmailVerificationConfirmResponse> confirmEmailVerification(
            @Valid @RequestBody EmailVerificationConfirmRequest request
    ) {
        return BaseResponse.success(emailVerificationService.confirm(request));
    }

    @PostMapping("/signup")
    public ResponseEntity<BaseResponse<SessionResponse>> signUp(
            @Valid @RequestBody SignUpRequest request
    ) {
        SessionResponse response = authService.signUp(request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(BaseResponse.success(
                        "AUTH_SIGNUP_SUCCESS",
                        "회원가입이 완료되었습니다.",
                        response
                ));
    }
}
