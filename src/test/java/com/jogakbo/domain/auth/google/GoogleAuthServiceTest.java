package com.jogakbo.domain.auth.google;

import com.jogakbo.domain.auth.dto.GoogleLoginRequest;
import com.jogakbo.domain.auth.dto.GoogleLoginResponse;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.repository.GoogleSignupTokenRepository;
import com.jogakbo.domain.auth.service.*;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GoogleAuthServiceTest {
    final GoogleTokenVerifier google = mock(GoogleTokenVerifier.class);
    final MemberRepository members = mock(MemberRepository.class);
    final GoogleSignupTokenRepository tokens = mock(GoogleSignupTokenRepository.class);
    final SignupService signup = mock(SignupService.class);
    final SessionService sessions = mock(SessionService.class);
    final GoogleAuthService service = new GoogleAuthService(google, members, tokens, signup, sessions);

    @Test
    void newGoogleUserReceivesSignupTokenWithoutCreatingMemberOrSession() {
        when(google.verify("credential")).thenReturn(payload(true));
        GoogleLoginResponse response = service.login(new GoogleLoginRequest("credential"));
        assertThat(response.status()).isEqualTo("SIGNUP_REQUIRED");
        assertThat(response.email()).isEqualTo("user@gmail.com");
        assertThat(response.expiresInSeconds()).isEqualTo(600);
        assertThat(response.session()).isNull();
        verifyNoInteractions(signup, sessions);
        verify(members, never()).save(any());
        verify(tokens).save(any());
    }

    @Test
    void unverifiedEmailCannotLogin() {
        when(google.verify("credential")).thenReturn(payload(false));
        assertThatThrownBy(() -> service.login(new GoogleLoginRequest("credential")))
                .isInstanceOf(CustomException.class).extracting(e -> ((CustomException) e).getErrorCode())
                .isEqualTo(AuthErrorCode.GOOGLE_EMAIL_NOT_VERIFIED);
    }

    @Test
    void existingEmailCannotAutomaticallyLink() {
        when(google.verify("credential")).thenReturn(payload(true));
        when(members.existsByEmail("user@gmail.com")).thenReturn(true);
        assertThatThrownBy(() -> service.login(new GoogleLoginRequest("credential")))
                .isInstanceOf(CustomException.class).extracting(e -> ((CustomException) e).getErrorCode())
                .isEqualTo(AuthErrorCode.GOOGLE_ACCOUNT_LINK_REQUIRED);
        verifyNoInteractions(tokens, signup, sessions);
    }

    private GoogleTokenPayload payload(boolean verified) {
        return new GoogleTokenPayload("subject", "User@Gmail.com", verified, "Name", null, "ko");
    }
}
