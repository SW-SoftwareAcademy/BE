package com.jogakbo.domain.auth.google;

import com.jogakbo.domain.auth.dto.GoogleLoginRequest;
import com.jogakbo.domain.auth.dto.GoogleLoginResponse;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.service.GoogleAuthService;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class GoogleAuthServiceTest {

    @Mock
    private GoogleTokenVerifier googleTokenVerifier;

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    private GoogleAuthService googleAuthService;

    @BeforeEach
    void setUp() {
        googleAuthService = new GoogleAuthService(
                googleTokenVerifier,
                memberRepository,
                jwtTokenProvider
        );
    }

    @Test
    @DisplayName("처음 로그인한 Google 사용자는 회원을 생성하고 액세스 토큰을 발급한다")
    void loginNewGoogleMember() {
        GoogleTokenPayload payload = payload(true);
        given(googleTokenVerifier.verify("google-id-token")).willReturn(payload);
        given(memberRepository.findByGoogleSubject("google-subject-12345678")).willReturn(Optional.empty());
        given(memberRepository.findByEmail("user@gmail.com")).willReturn(Optional.empty());
        given(memberRepository.save(any(Member.class))).willAnswer(invocation -> invocation.getArgument(0));
        given(jwtTokenProvider.createAccessToken(any(Member.class))).willReturn("access-token");
        given(jwtTokenProvider.getAccessTokenExpirationSeconds()).willReturn(1800L);

        GoogleLoginResponse response = googleAuthService.login(new GoogleLoginRequest("google-id-token"));

        assertThat(response.accessToken()).isEqualTo("access-token");
        assertThat(response.email()).isEqualTo("user@gmail.com");
        assertThat(response.nickname()).isEqualTo("Google User_12345678");
        assertThat(response.newMember()).isTrue();
    }

    @Test
    @DisplayName("Google에서 인증하지 않은 이메일은 로그인할 수 없다")
    void rejectUnverifiedEmail() {
        given(googleTokenVerifier.verify("google-id-token")).willReturn(payload(false));

        assertThatThrownBy(() -> googleAuthService.login(new GoogleLoginRequest("google-id-token")))
                .isInstanceOf(CustomException.class)
                .extracting(exception -> ((CustomException) exception).getErrorCode())
                .isEqualTo(AuthErrorCode.GOOGLE_EMAIL_NOT_VERIFIED);
    }

    @Test
    @DisplayName("같은 이메일의 일반 계정이 있으면 자동으로 Google 계정을 연결하지 않는다")
    void requireAccountLinkForExistingLocalMember() {
        Member localMember = Member.createLocal(
                "user@gmail.com",
                "encoded-password",
                "기존회원",
                "KR",
                "ko"
        );
        given(googleTokenVerifier.verify("google-id-token")).willReturn(payload(true));
        given(memberRepository.findByGoogleSubject("google-subject-12345678")).willReturn(Optional.empty());
        given(memberRepository.findByEmail("user@gmail.com")).willReturn(Optional.of(localMember));

        assertThatThrownBy(() -> googleAuthService.login(new GoogleLoginRequest("google-id-token")))
                .isInstanceOf(CustomException.class)
                .extracting(exception -> ((CustomException) exception).getErrorCode())
                .isEqualTo(AuthErrorCode.GOOGLE_ACCOUNT_LINK_REQUIRED);
    }

    private GoogleTokenPayload payload(boolean emailVerified) {
        return new GoogleTokenPayload(
                "google-subject-12345678",
                "User@Gmail.com",
                emailVerified,
                "Google User",
                "https://example.com/profile.png",
                "ko_KR"
        );
    }
}
