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
import com.jogakbo.domain.auth.dto.request.NameCheckRequest;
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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = """
        **이메일 회원가입**

        약관 조회 → 닉네임 중복 확인 → 인증번호 발송 및 확인 → 회원가입 → 로그인

        **비밀번호 재설정**

        이메일 가입 계정으로 재설정 메일 요청 → 이메일에서 링크의 `token` 복사
        → 링크 검증 → 새 비밀번호 설정 → 새 비밀번호로 로그인

        링크 검증과 새 비밀번호 설정에 같은 토큰을 사용합니다. 기존 비밀번호와 다른 값을 입력합니다.

        **Google 로그인**

        `GOOGLE_CLIENT_ID`에 설정한 클라이언트의 Google ID 토큰을 받아 `credential`에 넣고 Google 로그인을 실행합니다.

        - `LOGIN_SUCCESS`는 로그인 완료입니다.
        - `SIGNUP_REQUIRED`면 응답의 `signupToken`을 복사합니다.
          약관 조회 → 닉네임 중복 확인 → `signupToken`으로 Google 회원가입을 진행합니다.
        """)
@SecurityRequirements
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final String TEST_EMAIL_EXAMPLE = """
            {"email": "example@gmail.com"}
            """;
    private static final String REFRESH_TOKEN_EXAMPLE = """
            {"refreshToken": ""}
            """;
    private static final String SIGNUP_AGREEMENTS_EXAMPLE = """
            [
              {"termsId": "SERVICE_TERMS", "agreed": true},
              {"termsId": "PRIVACY", "agreed": true},
              {"termsId": "AGE_OVER14", "agreed": true},
              {"termsId": "MARKETING", "agreed": false}
            ]
            """;

    private final AuthService authService;
    private final EmailVerificationService emailVerificationService;
    private final GoogleAuthService googleAuthService;
    private final LoginService loginService;
    private final SessionService sessionService;
    private final AvailabilityService availabilityService;
    private final PasswordResetService passwordResetService;

    @Operation(summary = "이메일 로그인", description = "이메일과 비밀번호로 로그인합니다. 비밀번호가 올바른 정지 계정은 AUTH403_01과 data.accountStatus=SUSPENDED, reason(없으면null), suspendedUntil(무기한이면null), indefinite를 반환합니다. 토큰은 발급하지 않으며 잘못된 비밀번호에는 정지 정보를 제공하지 않습니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {"email": "example@gmail.com", "password": "Test1234"}
                            """))))
    @PostMapping("/login")
    public BaseResponse<SessionResponse> login(@Valid @RequestBody LoginRequest request) {
        return BaseResponse.success(loginService.login(request, false));
    }

    @Operation(summary = "관리자 로그인",
            description = "비밀번호 인증이 5회 실패하면 30분간 잠깁니다. 없는 이메일과 비관리자 이메일의 잘못된 비밀번호에도 같은 remainingAttempts·잠금 응답을 제공합니다. Retry-After 헤더는 남은 잠금 시간을 초 단위로 반환합니다. 비밀번호가 맞는 비관리자는 AUTH403_02입니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {"email": "example@gmail.com", "password": "Test1234"}
                            """))))
    @PostMapping("/admin/login")
    public BaseResponse<SessionResponse> adminLogin(@Valid @RequestBody LoginRequest request) {
        return BaseResponse.success(loginService.login(request, true));
    }

    @Operation(summary = "로그인 토큰 갱신",
            description = "최신 refreshToken으로 토큰을 갱신합니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = REFRESH_TOKEN_EXAMPLE))))
    @PostMapping("/tokens/refresh")
    public BaseResponse<SessionResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return BaseResponse.success(sessionService.refresh(request.refreshToken()));
    }

    @Operation(summary = "현재 기기 로그아웃", description = "현재 기기의 refreshToken을 보냅니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = REFRESH_TOKEN_EXAMPLE))))
    @PostMapping("/logout")
    public BaseResponse<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
        sessionService.logout(request.refreshToken());
        return BaseResponse.success(null);
    }

    @Operation(summary = "Google 로그인", description = "Google에서 받은 ID 토큰을 보냅니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {"credential": ""}
                            """))))
    @PostMapping("/google")
    public BaseResponse<GoogleLoginResponse> googleLogin(
            @Valid @RequestBody GoogleLoginRequest request
    ) {
        return BaseResponse.success(googleAuthService.login(request));
    }

    @Operation(summary = "Google 회원가입 완료",
            description = "Google 로그인에서 받은 signupToken으로 가입합니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {
                              "signupToken": "",
                              "memberType": "FAN",
                              "nickname": "one",
                              "ageGroup": "TWENTIES",
                              "countryCode": "JP",
                              "preferredLanguage": "ko",
                              "agreements":
                            """ + SIGNUP_AGREEMENTS_EXAMPLE + "}"))))
    @PostMapping("/google/signup")
    public ResponseEntity<BaseResponse<SessionResponse>> googleSignup(@Valid @RequestBody GoogleSignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(BaseResponse.success(
                "AUTH_SIGNUP_SUCCESS", "회원가입이 완료되었습니다.", googleAuthService.completeSignup(request)));
    }

    @Operation(summary = "Google 회원가입 취소", description = "발급받은 signupToken을 폐기합니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {"signupToken": ""}
                            """))))
    @PostMapping("/google/signup/cancel")
    public BaseResponse<Void> cancelGoogleSignup(@Valid @RequestBody GoogleSignupCancelRequest request) {
        googleAuthService.cancelSignup(request.signupToken());
        return BaseResponse.success(null);
    }

    @Operation(summary = "이메일 인증번호 발송",
            description = "가입하지 않은 이메일로 6자리 인증번호를 보냅니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = TEST_EMAIL_EXAMPLE))))
    @PostMapping("/email-verifications")
    public BaseResponse<EmailVerificationSendResponse> sendEmailVerification(
            @Valid @RequestBody EmailVerificationSendRequest request
    ) {
        return BaseResponse.success(emailVerificationService.sendCode(request));
    }

    @Operation(summary = "이메일 인증번호 확인",
            description = "메일로 받은 인증번호를 확인하고 verificationToken을 반환합니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {"email": "example@gmail.com", "code": "123456"}
                            """))))
    @PostMapping("/email-verifications/confirm")
    public BaseResponse<EmailVerificationConfirmResponse> confirmEmailVerification(
            @Valid @RequestBody EmailVerificationConfirmRequest request
    ) {
        return BaseResponse.success(emailVerificationService.confirm(request));
    }

    @Operation(summary = "이메일 회원가입",
            description = "인증번호 확인에서 받은 verificationToken으로 가입합니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {
                              "email": "example@gmail.com",
                              "verificationToken": "",
                              "password": "Test1234",
                              "passwordConfirm": "Test1234",
                              "memberType": "FAN",
                              "nickname": "one",
                              "ageGroup": "TWENTIES",
                              "countryCode": "JP",
                              "preferredLanguage": "ko",
                              "agreements":
                            """ + SIGNUP_AGREEMENTS_EXAMPLE + "}"))))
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
    @Operation(summary = "가입 이름 중복 확인", description = """
            팬 닉네임과 작가 활동명은 2~10자입니다. 작가 활동명은 단어 사이 공백을 허용하며 연속 공백은 하나로 정리합니다.
            이메일과 Google 가입에도 같은 이름 규칙을 적용합니다.
            """)
    @GetMapping("/check-name")
    public BaseResponse<AvailabilityService.NameAvailability> checkName(
            @Valid @ParameterObject @ModelAttribute NameCheckRequest request
    ) {
        return BaseResponse.success(availabilityService.checkName(request.memberType(), request.name()));
    }

    @Operation(summary = "비밀번호 재설정 메일 요청",
            description = "비밀번호 재설정 요청을 접수합니다. 가입 여부·가입 방식·계정 상태·재발송 제한·메일 발송 결과와 관계없이 같은 성공 응답을 반환합니다. 재발송은 서버에서 60초 간격으로 제한하며, 재설정 가능한 계정에만 링크를 보냅니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = TEST_EMAIL_EXAMPLE))))
    @PostMapping("/password-reset-requests")
    public BaseResponse<PasswordResetService.SendResponse> requestPasswordReset(
            @Valid @RequestBody PasswordResetMailRequest request
    ) {
        return BaseResponse.success(passwordResetService.request(request.email()));
    }

    @Operation(summary = "비밀번호 재설정 링크 검증", description = "메일 링크의 token을 확인합니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {"token": ""}
                            """))))
    @PostMapping("/password-reset-tokens/verify")
    public BaseResponse<PasswordResetService.VerifyResponse> verifyPasswordResetToken(
            @Valid @RequestBody PasswordResetVerifyRequest request
    ) {
        return BaseResponse.success(passwordResetService.verify(request.token()));
    }

    @Operation(summary = "새 비밀번호 설정", description = "메일 링크의 token과 기존과 다른 비밀번호를 입력합니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(examples = @ExampleObject(value = """
                            {"token": "", "password": "Test1234", "passwordConfirm": "Test1234"}
                            """))))
    @PostMapping("/password-resets")
    public BaseResponse<PasswordResetService.ResetResponse> resetPassword(
            @Valid @RequestBody PasswordResetRequest request
    ) {
        return BaseResponse.success(passwordResetService.reset(request));
    }
}
