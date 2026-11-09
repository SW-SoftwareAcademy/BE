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
import com.jogakbo.domain.auth.dto.request.EmailCheckRequest;
import com.jogakbo.domain.auth.dto.request.PasswordResetMailRequest;
import com.jogakbo.domain.auth.dto.request.PasswordResetRequest;
import com.jogakbo.domain.auth.dto.request.PasswordResetVerifyRequest;
import com.jogakbo.domain.auth.dto.request.LoginRequest;
import com.jogakbo.domain.auth.dto.request.RefreshTokenRequest;
import com.jogakbo.domain.auth.dto.response.SessionResponse;
import com.jogakbo.domain.auth.service.LoginService;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.auth.dto.request.GoogleSignupRequest;
import com.jogakbo.domain.auth.dto.request.GoogleSignupCancelRequest;
import com.jogakbo.domain.auth.service.AvailabilityService;
import com.jogakbo.domain.auth.service.PasswordResetService;
import com.jogakbo.domain.auth.service.TermsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = "인증 및 회원가입 API")
@SecurityRequirements
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final EmailVerificationService emailVerificationService;
    private final GoogleAuthService googleAuthService;
    private final LoginService loginService;
    private final SessionService sessionService;
    private final AvailabilityService availabilityService;
    private final TermsService termsService;
    private final PasswordResetService passwordResetService;

    @Operation(summary = "이메일 로그인", description = "이메일과 비밀번호를 확인하고 로그인 토큰을 발급합니다.")
    @PostMapping("/login")
    public BaseResponse<SessionResponse> login(@Valid @RequestBody LoginRequest request) {
        return BaseResponse.success(loginService.login(request, false));
    }

    @Operation(summary = "관리자 로그인", description = "관리자 계정을 확인하고 로그인 토큰을 발급합니다.")
    @PostMapping("/admin/login")
    public BaseResponse<SessionResponse> adminLogin(@Valid @RequestBody LoginRequest request) {
        return BaseResponse.success(loginService.login(request, true));
    }

    @Operation(summary = "로그인 토큰 갱신", description = "리프레시 토큰으로 새 액세스 토큰과 리프레시 토큰을 발급합니다.")
    @PostMapping("/tokens/refresh")
    public BaseResponse<SessionResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return BaseResponse.success(sessionService.refresh(request.refreshToken()));
    }

    @Operation(summary = "현재 기기 로그아웃", description = "전달한 리프레시 토큰에 해당하는 기기의 로그인 세션을 종료합니다.")
    @PostMapping("/logout")
    public BaseResponse<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
        sessionService.logout(request.refreshToken());
        return BaseResponse.success(null);
    }

    @Operation(summary = "Google 로그인 및 가입 여부 확인", description = "기존 회원은 로그인하고, 신규 사용자는 가입 완료에 필요한 임시 토큰을 받습니다.")
    @PostMapping("/google")
    public BaseResponse<GoogleLoginResponse> googleLogin(
            @Valid @RequestBody GoogleLoginRequest request
    ) {
        return BaseResponse.success(googleAuthService.login(request));
    }

    @Operation(summary = "Google 회원가입 완료", description = "추가 정보와 약관 동의를 저장하고 Google 회원가입을 완료합니다.")
    @PostMapping("/google/signup")
    public ResponseEntity<BaseResponse<SessionResponse>> googleSignup(@Valid @RequestBody GoogleSignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(BaseResponse.success(
                "AUTH_SIGNUP_SUCCESS", "회원가입이 완료되었습니다.", googleAuthService.completeSignup(request)));
    }

    @Operation(summary = "Google 회원가입 취소", description = "회원 생성 전 발급한 가입 임시 토큰을 폐기합니다.")
    @PostMapping("/google/signup/cancel")
    public BaseResponse<Void> cancelGoogleSignup(@Valid @RequestBody GoogleSignupCancelRequest request) {
        googleAuthService.cancelSignup(request.signupToken());
        return BaseResponse.success(null);
    }

    @Operation(summary = "회원가입 이메일 인증번호 발송", description = "입력한 이메일로 5분 동안 유효한 인증번호를 보냅니다.")
    @PostMapping("/email-verifications")
    public BaseResponse<EmailVerificationSendResponse> sendEmailVerification(
            @Valid @RequestBody EmailVerificationSendRequest request
    ) {
        return BaseResponse.success(emailVerificationService.sendCode(request));
    }

    @Operation(summary = "회원가입 이메일 인증번호 확인", description = "인증번호를 확인하고 회원가입에 사용할 일회용 인증 증명을 발급합니다.")
    @PostMapping("/email-verifications/confirm")
    public BaseResponse<EmailVerificationConfirmResponse> confirmEmailVerification(
            @Valid @RequestBody EmailVerificationConfirmRequest request
    ) {
        return BaseResponse.success(emailVerificationService.confirm(request));
    }

    @Operation(summary = "이메일 회원가입", description = "이메일 인증 증명과 가입 정보, 약관 동의를 확인하고 회원가입 후 로그인합니다.")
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
    @Operation(summary = "이메일 중복 확인", description = "회원가입에 사용할 수 있는 이메일인지 확인합니다.")
    @GetMapping("/check-email")
    public BaseResponse<AvailabilityService.EmailAvailability> checkEmail(
            @Valid @ParameterObject @ModelAttribute EmailCheckRequest request
    ) {
        return BaseResponse.success(availabilityService.checkEmail(request.email()));
    }

    @Operation(summary = "팬 닉네임 중복 확인", description = "팬 닉네임의 형식과 사용 가능 여부를 확인합니다.")
    @GetMapping("/check-nickname")
    public BaseResponse<AvailabilityService.NameAvailability> checkNickname(
            @Parameter(description = "확인할 팬 닉네임") @RequestParam String nickname
    ) {
        return BaseResponse.success(availabilityService.checkNickname(nickname));
    }

    @Operation(summary = "작가 활동명 중복 확인", description = "작가 활동명의 형식과 사용 가능 여부를 확인합니다.")
    @GetMapping("/check-artist-name")
    public BaseResponse<AvailabilityService.ArtistNameAvailability> checkArtistName(
            @Parameter(description = "확인할 작가 활동명") @RequestParam String artistName
    ) {
        return BaseResponse.success(availabilityService.checkArtistName(artistName));
    }

    @Operation(summary = "가입 약관 조회", description = "회원가입에 필요한 현재 게시 약관과 동의 항목의 버전을 조회합니다.")
    @GetMapping("/terms")
    public BaseResponse<TermsService.TermsResponse> terms() {
        return BaseResponse.success(termsService.getTerms());
    }

    @Operation(summary = "비밀번호 재설정 메일 요청", description = "30분 동안 유효한 비밀번호 재설정 링크를 이메일로 보냅니다.")
    @PostMapping("/password-reset-requests")
    public BaseResponse<PasswordResetService.SendResponse> requestPasswordReset(
            @Valid @RequestBody PasswordResetMailRequest request
    ) {
        return BaseResponse.success(passwordResetService.request(request.email()));
    }

    @Operation(summary = "비밀번호 재설정 링크 검증", description = "메일로 받은 재설정 토큰이 유효한지 확인합니다.")
    @PostMapping("/password-reset-tokens/verify")
    public BaseResponse<PasswordResetService.VerifyResponse> verifyPasswordResetToken(
            @Valid @RequestBody PasswordResetVerifyRequest request
    ) {
        return BaseResponse.success(passwordResetService.verify(request.token()));
    }

    @Operation(summary = "새 비밀번호 설정", description = "비밀번호를 변경하고 모든 기기의 로그인 세션을 종료합니다.")
    @PostMapping("/password-resets")
    public BaseResponse<PasswordResetService.ResetResponse> resetPassword(
            @Valid @RequestBody PasswordResetRequest request
    ) {
        return BaseResponse.success(passwordResetService.reset(request));
    }
}
