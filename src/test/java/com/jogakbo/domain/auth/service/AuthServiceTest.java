package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.SignUpRequest;
import com.jogakbo.domain.auth.entity.EmailVerification;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.repository.EmailVerificationRepository;
import com.jogakbo.domain.member.entity.AgeGroup;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class AuthServiceTest {
    final EmailVerificationRepository verifications = mock(EmailVerificationRepository.class);
    final SignupService signup = mock(SignupService.class);
    final PasswordEncoder passwords = mock(PasswordEncoder.class);
    final AuthService service = new AuthService(verifications, passwords, signup);

    @Test
    void mismatchedPasswordDoesNotConsumeProof() {
        assertError(request("proof", "different"), AuthErrorCode.PASSWORD_MISMATCH);
        verifyNoInteractions(verifications, signup);
    }

    @Test
    void absentProofCannotSignup() {
        when(verifications.findFirstByEmailOrderByIdDesc("user@example.com")).thenReturn(Optional.empty());
        assertError(request("proof", "password1"), AuthErrorCode.INVALID_EMAIL_PROOF);
        verifyNoInteractions(signup);
    }

    @Test
    void wrongExpiredOrConsumedProofCannotSignup() {
        EmailVerification verification = EmailVerification.create("user@example.com", "code", LocalDateTime.now().plusMinutes(5));
        verification.verify(LocalDateTime.now());
        verification.issueProof(SecretTokens.hash("correct"));
        when(verifications.findFirstByEmailOrderByIdDesc("user@example.com")).thenReturn(Optional.of(verification));
        assertError(request("wrong", "password1"), AuthErrorCode.INVALID_EMAIL_PROOF);
        verification.consume(LocalDateTime.now());
        assertError(request("correct", "password1"), AuthErrorCode.INVALID_EMAIL_PROOF);
        verifyNoInteractions(signup);
    }

    private SignUpRequest request(String token, String confirm) {
        return new SignUpRequest(" User@Example.com ", token, "password1", confirm, MemberType.FAN,
                "조각보", null, AgeGroup.TWENTIES, List.of(), "KR", "ko");
    }

    private void assertError(SignUpRequest request, AuthErrorCode code) {
        assertThatThrownBy(() -> service.signUp(request)).isInstanceOf(CustomException.class)
                .extracting(e -> ((CustomException) e).getErrorCode()).isEqualTo(code);
    }
}
