package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.EmailVerificationConfirmRequest;
import com.jogakbo.domain.auth.dto.EmailVerificationConfirmResponse;
import com.jogakbo.domain.auth.dto.EmailVerificationSendRequest;
import com.jogakbo.domain.auth.dto.EmailVerificationSendResponse;
import com.jogakbo.domain.auth.entity.EmailVerification;
import com.jogakbo.domain.auth.entity.EmailVerificationQuota;
import com.jogakbo.domain.auth.exception.RetryAfterException;
import com.jogakbo.domain.auth.repository.EmailVerificationQuotaRepository;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.mail.EmailVerificationSender;
import com.jogakbo.domain.auth.repository.EmailVerificationRepository;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class EmailVerificationService {

    private static final int CODE_BOUND = 1_000_000;
    private static final int EXPIRATION_MINUTES = 3;

    private final EmailVerificationRepository emailVerificationRepository;
    private final MemberRepository memberRepository;
    private final EmailVerificationSender emailVerificationSender;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationQuotaRepository quotaRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    @Transactional
    public EmailVerificationSendResponse sendCode(EmailVerificationSendRequest request) {
        String email = normalizeEmail(request.email());
        if (memberRepository.existsByEmail(email)) {
            throw new CustomException(AuthErrorCode.EMAIL_ALREADY_EXISTS);
        }

        quotaRepository.ensureExists(email);
        EmailVerificationQuota quota = quotaRepository.findLockedByEmail(email).orElseThrow();
        LocalDateTime now = LocalDateTime.now();
        if (quota.isLimited(now)) {
            throw rateLimited(now, now.toLocalDate().plusDays(1).atStartOfDay());
        }
        emailVerificationRepository.findFirstByEmailOrderByIdDesc(email).ifPresent(latest -> {
            if (latest.getCreatedAt().plusSeconds(60).isAfter(now)) {
                throw rateLimited(now, latest.getCreatedAt().plusSeconds(60));
            }
        });

        String code = String.format("%06d", secureRandom.nextInt(CODE_BOUND));
        EmailVerification verification = EmailVerification.create(
                email,
                passwordEncoder.encode(code),
                now.plusMinutes(EXPIRATION_MINUTES)
        );
        emailVerificationRepository.save(verification);

        try {
            emailVerificationSender.send(email, code);
        } catch (MailException exception) {
            log.error("이메일 인증번호 발송에 실패했습니다.");
            throw new CustomException(AuthErrorCode.EMAIL_SEND_FAILED);
        }
        quota.recordSent(now);

        return new EmailVerificationSendResponse(EXPIRATION_MINUTES * 60);
    }

    @Transactional(noRollbackFor = CustomException.class)
    public EmailVerificationConfirmResponse confirm(EmailVerificationConfirmRequest request) {
        String email = normalizeEmail(request.email());
        EmailVerification verification = emailVerificationRepository
                .findFirstByEmailOrderByIdDesc(email)
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_VERIFICATION_CODE));

        LocalDateTime now = LocalDateTime.now();
        if (verification.getInvalidatedAt() != null) {
            throw new CustomException(AuthErrorCode.VERIFICATION_ATTEMPTS_EXHAUSTED);
        }
        if (verification.isCodeExpired(now)) {
            throw new CustomException(AuthErrorCode.EXPIRED_VERIFICATION_CODE);
        }
        if (verification.getConsumedAt() != null) {
            throw new CustomException(AuthErrorCode.INVALID_VERIFICATION_CODE);
        }
        if (!passwordEncoder.matches(request.code(), verification.getCodeHash())) {
            verification.recordFailure(now);
            if (verification.getInvalidatedAt() != null) {
                throw new CustomException(AuthErrorCode.VERIFICATION_ATTEMPTS_EXHAUSTED);
            }
            throw new CustomException(AuthErrorCode.INVALID_VERIFICATION_CODE,
                    Map.of("failedAttempts", verification.getFailedAttempts(),
                           "maxAttempts", EmailVerification.MAX_ATTEMPTS));
        }

        String proof = SecretTokens.generate();
        verification.issueProof(SecretTokens.hash(proof), now);
        return new EmailVerificationConfirmResponse(email, true, proof, EmailVerification.PROOF_TTL.toSeconds());
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private RetryAfterException rateLimited(LocalDateTime now, LocalDateTime availableAt) {
        return new RetryAfterException(AuthErrorCode.EMAIL_VERIFICATION_RATE_LIMITED,
                (Duration.between(now, availableAt).toMillis() + 999) / 1000);
    }
}
