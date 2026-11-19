package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.SignUpRequest;
import com.jogakbo.domain.auth.dto.response.SessionResponse;
import com.jogakbo.domain.auth.entity.EmailVerification;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.repository.EmailVerificationRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final EmailVerificationRepository emailVerificationRepository;
    private final PasswordEncoder passwordEncoder;
    private final SignupService signupService;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SessionResponse signUp(SignUpRequest request) {
        if (!request.password().equals(request.passwordConfirm())) {
            throw new CustomException(AuthErrorCode.PASSWORD_MISMATCH);
        }
        if (request.verificationToken() == null || request.verificationToken().isBlank()) {
            throw new CustomException(AuthErrorCode.INVALID_EMAIL_PROOF);
        }
        EmailVerification verification = emailVerificationRepository.findFirstByEmailOrderByIdDesc(request.email())
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_EMAIL_PROOF));
        LocalDateTime now = LocalDateTime.now();
        if (verification.getConsumedAt() != null || verification.getInvalidatedAt() != null
                || verification.isProofExpired(now)
                || !SecretTokens.hash(request.verificationToken()).equals(verification.getProofHash())) {
            throw new CustomException(AuthErrorCode.INVALID_EMAIL_PROOF);
        }
        Member member = signupService.createMember(request.email(), null, passwordEncoder.encode(request.password()),
                request.memberType(), request.nickname(), request.artistName(), request.ageGroup(),
                request.countryCode(), request.preferredLanguage(), request.agreements());
        verification.consume(now);
        return signupService.createSession(member);
    }
}
