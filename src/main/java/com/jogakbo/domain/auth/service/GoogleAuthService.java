package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.GoogleLoginRequest;
import com.jogakbo.domain.auth.dto.GoogleLoginResponse;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.google.GoogleTokenPayload;
import com.jogakbo.domain.auth.google.GoogleTokenVerifier;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.security.jwt.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class GoogleAuthService {

    private static final int NICKNAME_BASE_MAX_LENGTH = 20;
    private static final int SUBJECT_SUFFIX_LENGTH = 8;

    private final GoogleTokenVerifier googleTokenVerifier;
    private final MemberRepository memberRepository;
    private final JwtTokenProvider jwtTokenProvider;

    @Transactional
    public GoogleLoginResponse login(GoogleLoginRequest request) {
        GoogleTokenPayload payload = googleTokenVerifier.verify(request.credential());
        validatePayload(payload);

        Optional<Member> existingMember = memberRepository.findByGoogleSubject(payload.subject());
        boolean newMember = existingMember.isEmpty();
        Member member = existingMember.orElseGet(() -> createGoogleMember(payload));

        String accessToken = jwtTokenProvider.createAccessToken(member);
        return GoogleLoginResponse.of(
                accessToken,
                jwtTokenProvider.getAccessTokenExpirationSeconds(),
                member,
                newMember
        );
    }

    private Member createGoogleMember(GoogleTokenPayload payload) {
        String email = payload.email().trim().toLowerCase(Locale.ROOT);
        if (memberRepository.findByEmail(email).isPresent()) {
            throw new CustomException(AuthErrorCode.GOOGLE_ACCOUNT_LINK_REQUIRED);
        }

        Member member = Member.createGoogle(
                email,
                payload.subject(),
                createNickname(payload.name(), payload.subject()),
                normalizeLocale(payload.locale())
        );
        return memberRepository.save(member);
    }

    private void validatePayload(GoogleTokenPayload payload) {
        if (payload.subject() == null || payload.subject().isBlank()
                || payload.email() == null || payload.email().isBlank()) {
            throw new CustomException(AuthErrorCode.INVALID_GOOGLE_TOKEN);
        }
        if (!payload.emailVerified()) {
            throw new CustomException(AuthErrorCode.GOOGLE_EMAIL_NOT_VERIFIED);
        }
    }

    private String createNickname(String name, String subject) {
        String base = name == null || name.isBlank() ? "GoogleUser" : name.trim();
        if (base.length() > NICKNAME_BASE_MAX_LENGTH) {
            base = base.substring(0, NICKNAME_BASE_MAX_LENGTH);
        }
        int suffixStart = Math.max(0, subject.length() - SUBJECT_SUFFIX_LENGTH);
        return base + "_" + subject.substring(suffixStart);
    }

    private String normalizeLocale(String locale) {
        if (locale == null || locale.isBlank()) {
            return null;
        }
        String normalized = locale.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        return normalized.length() <= 10 ? normalized : normalized.substring(0, 10);
    }
}
