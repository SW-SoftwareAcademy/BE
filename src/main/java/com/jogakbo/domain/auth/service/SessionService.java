package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.response.SessionResponse;
import com.jogakbo.domain.auth.entity.RefreshToken;
import com.jogakbo.domain.auth.event.AuthSessionRevoked;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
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
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SessionService {
    private static final long REFRESH_SECONDS = 14 * 24 * 60 * 60;
    private final RefreshTokenRepository refreshTokenRepository;
    private final MemberRepository memberRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final ApplicationEventPublisher events;
    private final com.jogakbo.domain.member.service.MemberSuspensionExpiry suspensionExpiry;
    private final com.jogakbo.domain.member.repository.MemberSanctionRepository sanctions;

    @Transactional
    public SessionResponse create(Member member) {
        Member locked = memberRepository.findLockedById(member.getId()).orElseThrow();
        suspensionExpiry.restoreIfExpired(locked);
        requireAvailableForLogin(locked);
        revoke(locked);
        locked.updateActiveSession(UUID.randomUUID().toString());
        return issue(locked);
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
        if (!token.getSessionId().equals(member.getActiveSessionId())) {
            throw new CustomException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }
        LocalDateTime now = LocalDateTime.now();
        if (token.getConsumedAt() != null) {
            revoke(member);
            throw new CustomException(AuthErrorCode.REUSED_REFRESH_TOKEN);
        }
        if (!token.getExpiresAt().isAfter(now)) {
            throw new CustomException(AuthErrorCode.INVALID_REFRESH_TOKEN);
        }
        requireActive(member);
        token.consume(now);
        return issue(member);
    }

    @Transactional
    public void logout(String rawToken) {
        refreshTokenRepository.findById(SecretTokens.hash(rawToken)).ifPresent(token ->
                memberRepository.findLockedById(token.getMemberId())
                        .filter(member -> token.getSessionId().equals(member.getActiveSessionId()))
                        .ifPresent(this::revoke));
    }

    @Transactional
    public void revokeAll(Member member) {
        memberRepository.findLockedById(member.getId()).ifPresent(this::revoke);
    }

    private void revoke(Member member) {
        String sessionId = member.getActiveSessionId();
        if (sessionId != null) {
            member.updateActiveSession(null);
            events.publishEvent(new AuthSessionRevoked(sessionId));
        }
    }

    @Transactional(readOnly = true)
    public boolean isActive(String sessionId, Long memberId, String role) {
        if (sessionId == null) return false;
        return memberRepository.findById(memberId)
                .filter(member -> sessionId.equals(member.getActiveSessionId()))
                .filter(member -> member.getStatus() == MemberStatus.ACTIVE && member.getRole().name().equals(role))
                .isPresent();
    }

    private SessionResponse issue(Member member) {
        String refresh = SecretTokens.generate();
        String sessionId = member.getActiveSessionId();
        refreshTokenRepository.save(RefreshToken.create(SecretTokens.hash(refresh), member.getId(), sessionId,
                LocalDateTime.now().plusSeconds(REFRESH_SECONDS)));
        return new SessionResponse(jwtTokenProvider.createAccessToken(member, sessionId),
                refresh, "Bearer", jwtTokenProvider.getAccessTokenExpirationSeconds(), REFRESH_SECONDS,
                SessionResponse.MemberInfo.from(member));
    }

    public static void requireActive(Member member) {
        if (member.getStatus() != MemberStatus.ACTIVE) {
            throw new CustomException(AuthErrorCode.ACCOUNT_UNAVAILABLE);
        }
    }

    /** 비밀번호 또는 Google 신원 확인을 마친 로그인 경로에서만 호출한다. */
    public void requireAvailableForLogin(Member member) {
        if(member.getStatus()==MemberStatus.SUSPENDED){
            var data=new java.util.LinkedHashMap<String,Object>();
            data.put("accountStatus","SUSPENDED");
            data.put("reason",sanctions.findFirstByMemberIdAndTypeOrderByCreatedAtDescIdDesc(member.getId(),
                    com.jogakbo.domain.member.entity.MemberSanction.Type.SUSPENSION).map(s->s.getReason()).orElse(null));
            data.put("suspendedUntil",member.getSuspendedUntil());data.put("indefinite",member.getSuspendedUntil()==null);
            throw new CustomException(AuthErrorCode.ACCOUNT_UNAVAILABLE,data);
        }
        requireActive(member);
    }
}
