package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.SignUpRequest;
import com.jogakbo.domain.auth.dto.SignUpResponse;
import com.jogakbo.domain.auth.entity.EmailVerification;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.repository.EmailVerificationRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private EmailVerificationRepository emailVerificationRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(memberRepository, emailVerificationRepository, passwordEncoder);
    }

    @Test
    @DisplayName("인증된 이메일로 회원가입하면 비밀번호를 암호화해 저장한다")
    void signUp() {
        SignUpRequest request = request(" User@Example.com ", "password1", "password1", "조각보");
        EmailVerification verification = EmailVerification.create(
                "user@example.com",
                "code-hash",
                LocalDateTime.now().plusMinutes(5)
        );
        verification.verify(LocalDateTime.now());

        given(emailVerificationRepository
                .findTopByEmailAndVerifiedAtIsNotNullAndConsumedAtIsNullOrderByCreatedAtDesc("user@example.com"))
                .willReturn(Optional.of(verification));
        given(passwordEncoder.encode("password1")).willReturn("encoded-password");
        given(memberRepository.save(any(Member.class))).willAnswer(invocation -> invocation.getArgument(0));

        SignUpResponse response = authService.signUp(request);

        assertThat(response.email()).isEqualTo("user@example.com");
        assertThat(response.nickname()).isEqualTo("조각보");
        assertThat(response.emailVerified()).isTrue();
        assertThat(verification.getConsumedAt()).isNotNull();
        verify(passwordEncoder).encode("password1");
    }

    @Test
    @DisplayName("비밀번호 확인이 일치하지 않으면 회원가입에 실패한다")
    void signUpWithMismatchedPassword() {
        SignUpRequest request = request("user@example.com", "password1", "password2", "조각보");

        assertThatThrownBy(() -> authService.signUp(request))
                .isInstanceOf(CustomException.class)
                .extracting(exception -> ((CustomException) exception).getErrorCode())
                .isEqualTo(AuthErrorCode.PASSWORD_MISMATCH);
    }

    @Test
    @DisplayName("이메일 인증을 하지 않으면 회원가입에 실패한다")
    void signUpWithoutEmailVerification() {
        SignUpRequest request = request("user@example.com", "password1", "password1", "조각보");
        given(emailVerificationRepository
                .findTopByEmailAndVerifiedAtIsNotNullAndConsumedAtIsNullOrderByCreatedAtDesc("user@example.com"))
                .willReturn(Optional.empty());

        assertThatThrownBy(() -> authService.signUp(request))
                .isInstanceOf(CustomException.class)
                .extracting(exception -> ((CustomException) exception).getErrorCode())
                .isEqualTo(AuthErrorCode.EMAIL_VERIFICATION_REQUIRED);
    }

    private SignUpRequest request(String email, String password, String passwordConfirm, String nickname) {
        return new SignUpRequest(
                email,
                password,
                passwordConfirm,
                nickname,
                "KR",
                "ko"
        );
    }
}
