package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.EmailVerificationConfirmRequest;
import com.jogakbo.domain.auth.dto.EmailVerificationConfirmResponse;
import com.jogakbo.domain.auth.dto.EmailVerificationSendRequest;
import com.jogakbo.domain.auth.entity.EmailVerification;
import com.jogakbo.domain.auth.mail.EmailVerificationSender;
import com.jogakbo.domain.auth.repository.EmailVerificationRepository;
import com.jogakbo.domain.member.repository.MemberRepository;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {

    @Mock
    private EmailVerificationRepository emailVerificationRepository;

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private EmailVerificationSender emailVerificationSender;

    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private com.jogakbo.domain.auth.repository.EmailVerificationQuotaRepository quotaRepository;

    private EmailVerificationService emailVerificationService;

    @BeforeEach
    void setUp() {
        emailVerificationService = new EmailVerificationService(
                emailVerificationRepository,
                memberRepository,
                emailVerificationSender,
                passwordEncoder,
                quotaRepository
        );
    }

    @Test
    @DisplayName("올바른 6자리 인증번호를 확인하면 이메일이 인증된다")
    void confirm() {
        EmailVerification verification = EmailVerification.create(
                "user@example.com",
                "code-hash",
                LocalDateTime.now().plusMinutes(5)
        );
        given(emailVerificationRepository.findFirstByEmailOrderByIdDesc("user@example.com"))
                .willReturn(Optional.of(verification));
        given(passwordEncoder.matches("123456", "code-hash")).willReturn(true);

        EmailVerificationConfirmResponse response = emailVerificationService.confirm(
                new EmailVerificationConfirmRequest("User@Example.com", "123456")
        );

        assertThat(response.email()).isEqualTo("user@example.com");
        assertThat(response.verified()).isTrue();
        assertThat(response.expiresInSeconds()).isEqualTo(1800);
        assertThat(verification.getVerifiedAt()).isNotNull();
    }

    @Test
    @DisplayName("인증번호 발송 응답은 3분 만료 시간을 반환한다")
    void sendCode() {
        com.jogakbo.domain.auth.entity.EmailVerificationQuota quota =
                org.springframework.beans.BeanUtils.instantiateClass(com.jogakbo.domain.auth.entity.EmailVerificationQuota.class);
        given(quotaRepository.findLockedByEmail("user@example.com")).willReturn(Optional.of(quota));
        given(passwordEncoder.encode(anyString())).willReturn("code-hash");

        int expiresInSeconds = emailVerificationService
                .sendCode(new EmailVerificationSendRequest("user@example.com"))
                .expiresInSeconds();

        assertThat(expiresInSeconds).isEqualTo(180);
    }
}
