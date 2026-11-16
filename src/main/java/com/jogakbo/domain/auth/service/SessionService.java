package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.response.SessionResponse;
import com.jogakbo.domain.auth.entity.AuthSession;
import com.jogakbo.domain.auth.entity.RefreshToken;
import com.jogakbo.domain.auth.event.AuthSessionRevoked;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.repository.AuthSessionRepository;
import com.jogakbo.domain.auth.repository.RefreshTokenRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.security.jwt.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class SessionService {
    private static final long REFRESH_SECONDS = 14 * 24 * 60 * 60;
    private final AuthSessionRepository sessionRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final MemberRepository memberRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final ApplicationEventPublisher events;

    @Transactional
    public SessionResponse create(Member member) {
        requireActive(member);
        AuthSession session = sessionRepository.save(AuthSession.create(member.getId()));
        return issue(member, session);
    }

    // Replay revocation must commit even though the response is an authentication error.
    @Transactional(noRollbackFor = CustomException.class)
    public SessionResponse refresh(String rawToken) {
        String hash = SecretTokens.hash(rawToken);
        Long memberId = refreshTokenRepository.findMemberIdByHash(hash)
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_REFRESH_TOKEN));
        Member member = memberRepository.findLockedById(memberId)
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_REFRESH_TOKEN));
        // All session mutations lock the member first, including password reset and login.
        RefreshToken token = refreshTokenRepository.findLockedByHash(hash).orElseThrow();
        AuthSession session = sessionRepository.findLockedById(token.getSessionId()).orElseThrow();
        LocalDateTime now = LocalDateTime.now();
        if (token.getConsumedAt() != null) {
            revoke(session, now);
            throw new CustomException(AuthErrorCode.REUSED_REFRESH_TOKEN);
        }
        if (session.getRevokedAt() != null || !token.getExpiresAt().isAfter(now)) {
            throw new CustomException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }
        requireActive(member);
        token.consume(now);
        return issue(member, session);
    }

    @Transactional
    public void logout(String rawToken) {
        refreshTokenRepository.findById(SecretTokens.hash(rawToken)).ifPresent(token -> {
            memberRepository.findLockedById(token.getMemberId()).ifPresent(member ->
                    sessionRepository.findLockedById(token.getSessionId())
                            .ifPresent(session -> revoke(session, LocalDateTime.now())));
        });
    }

    @Transactional
    public void revokeAll(Member member) {
        sessionRepository.findAllByMemberIdAndRevokedAtIsNull(member.getId())
                .forEach(session -> revoke(session, LocalDateTime.now()));
    }

    private void revoke(AuthSession session, LocalDateTime now) {
        session.revoke(now);
        events.publishEvent(new AuthSessionRevoked(session.getId()));
    }

    @Transactional(readOnly = true)
    public boolean isActive(String sessionId, Long memberId, String role) {
        if (sessionId == null) return false;
        return sessionRepository.findById(sessionId)
                .filter(session -> session.getMemberId().equals(memberId) && session.getRevokedAt() == null)
                .flatMap(session -> memberRepository.findById(memberId))
                .filter(member -> member.getStatus() == MemberStatus.ACTIVE && member.getRole().name().equals(role))
                .isPresent();
    }

    private SessionResponse issue(Member member, AuthSession session) {
        String refresh = SecretTokens.generate();
        refreshTokenRepository.save(RefreshToken.create(SecretTokens.hash(refresh), session,
                LocalDateTime.now().plusSeconds(REFRESH_SECONDS)));
        return new SessionResponse(jwtTokenProvider.createAccessToken(member, session.getId()),
                refresh, "Bearer", jwtTokenProvider.getAccessTokenExpirationSeconds(), REFRESH_SECONDS,
                SessionResponse.MemberInfo.from(member));
    }

    public static void requireActive(Member member) {
        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new CustomException(AuthErrorCode.ACCOUNT_UNAVAILABLE);
        }
    }
}
