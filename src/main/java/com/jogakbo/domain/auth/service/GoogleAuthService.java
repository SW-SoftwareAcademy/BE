package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.GoogleLoginRequest;
import com.jogakbo.domain.auth.dto.GoogleLoginResponse;
import com.jogakbo.domain.auth.dto.request.GoogleSignupRequest;
import com.jogakbo.domain.auth.dto.response.SessionResponse;
import com.jogakbo.domain.auth.entity.GoogleSignupToken;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.google.GoogleTokenPayload;
import com.jogakbo.domain.auth.google.GoogleTokenVerifier;
import com.jogakbo.domain.auth.repository.GoogleSignupTokenRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class GoogleAuthService {
    private final GoogleTokenVerifier googleTokenVerifier;
    private final MemberRepository memberRepository;
    private final GoogleSignupTokenRepository signupTokenRepository;
    private final SignupService signupService;
    private final SessionService sessionService;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public GoogleLoginResponse login(GoogleLoginRequest request) {
        GoogleTokenPayload payload = googleTokenVerifier.verify(request.credential());
        validatePayload(payload);
        Optional<Long> existingId = memberRepository.findIdByGoogleSubject(payload.subject());
        if (existingId.isPresent()) {
            Member member = memberRepository.findLockedById(existingId.get()).orElseThrow();
            return GoogleLoginResponse.loggedIn(sessionService.create(member));
        }
        String email = payload.email().trim().toLowerCase(Locale.ROOT);
        if (memberRepository.existsByEmail(email)) {
            throw new CustomException(AuthErrorCode.GOOGLE_ACCOUNT_LINK_REQUIRED);
        }
        String raw = SecretTokens.generate();
        signupTokenRepository.save(GoogleSignupToken.create(SecretTokens.hash(raw), payload.subject(), email));
        return GoogleLoginResponse.signupRequired(email, raw);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SessionResponse completeSignup(GoogleSignupRequest request) {
        GoogleSignupToken token = signupTokenRepository.findLockedByHash(SecretTokens.hash(request.signupToken()))
                .filter(GoogleSignupToken::isValid)
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_SIGNUP_TOKEN));
        Member member = signupService.createMember(token.getEmail(), token.getSubject(), null,
                request.memberType(), request.nickname(), request.artistName(), request.ageGroup(),
                request.countryCode(), request.preferredLanguage(), request.agreements());
        token.invalidate();
        return signupService.createSession(member);
    }

    @Transactional
    public void cancelSignup(String raw) {
        signupTokenRepository.findLockedByHash(SecretTokens.hash(raw)).ifPresent(GoogleSignupToken::invalidate);
    }

    private void validatePayload(GoogleTokenPayload payload) {
        if (payload == null || payload.subject() == null || payload.subject().isBlank() || payload.subject().length() > 255
                || payload.email() == null || payload.email().isBlank() || payload.email().trim().length() > 254) {
            throw new CustomException(AuthErrorCode.INVALID_GOOGLE_TOKEN);
        }
        if (!payload.emailVerified()) throw new CustomException(AuthErrorCode.GOOGLE_EMAIL_NOT_VERIFIED);
    }
}
