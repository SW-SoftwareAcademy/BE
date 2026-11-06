package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.SignUpRequest;
import com.jogakbo.domain.auth.dto.SignUpResponse;
import com.jogakbo.domain.auth.entity.EmailVerification;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.repository.EmailVerificationRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final MemberRepository memberRepository;
    private final EmailVerificationRepository emailVerificationRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public SignUpResponse signUp(SignUpRequest request) {
        validatePasswordConfirmation(request.password(), request.passwordConfirm());

        String email = normalizeEmail(request.email());
        String nickname = request.nickname().trim();

        if (memberRepository.existsByEmail(email)) {
            throw new CustomException(AuthErrorCode.EMAIL_ALREADY_EXISTS);
        }
        if (memberRepository.existsByNickname(nickname)) {
            throw new CustomException(AuthErrorCode.NICKNAME_ALREADY_EXISTS);
        }

        EmailVerification verification = emailVerificationRepository
                .findTopByEmailAndVerifiedAtIsNotNullAndConsumedAtIsNullOrderByCreatedAtDesc(email)
                .filter(candidate -> !candidate.isExpired(LocalDateTime.now()))
                .orElseThrow(() -> new CustomException(AuthErrorCode.EMAIL_VERIFICATION_REQUIRED));

        Member member = Member.createLocal(
                email,
                passwordEncoder.encode(request.password()),
                nickname,
                normalizeUpperCase(request.countryCode()),
                normalizeLowerCase(request.preferredLanguage())
        );

        Member savedMember = memberRepository.save(member);
        verification.consume(LocalDateTime.now());
        return SignUpResponse.from(savedMember);
    }

    private void validatePasswordConfirmation(String password, String passwordConfirm) {
        if (!password.equals(passwordConfirm)) {
            throw new CustomException(AuthErrorCode.PASSWORD_MISMATCH);
        }
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeUpperCase(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeLowerCase(String value) {
        return value == null || value.isBlank() ? null : value.trim().toLowerCase(Locale.ROOT);
    }
}
