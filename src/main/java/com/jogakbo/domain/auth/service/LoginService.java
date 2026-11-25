package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.request.LoginRequest;
import com.jogakbo.domain.auth.dto.response.SessionResponse;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.exception.RetryAfterException;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class LoginService {
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration USER_LOCK_DURATION = Duration.ofMinutes(5);
    private static final Duration ADMIN_LOCK_DURATION = Duration.ofMinutes(30);

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final com.jogakbo.domain.member.service.MemberSuspensionExpiry suspensionExpiry;

    @Transactional(noRollbackFor = CustomException.class)
    public SessionResponse login(LoginRequest request, boolean admin) {
        Member member = memberRepository.findLockedByEmail(request.email())
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_CREDENTIALS));
        MemberRole requiredRole = admin ? MemberRole.ADMIN : MemberRole.USER;
        if (member.getRole() != requiredRole) {
            if (admin && passwordMatches(request, member)) {
                throw new CustomException(AuthErrorCode.ADMIN_ACCESS_REQUIRED);
            }
            throw new CustomException(AuthErrorCode.INVALID_CREDENTIALS);
        }

        LocalDateTime now = LocalDateTime.now();
        if (member.getLoginLockedUntil() != null && member.getLoginLockedUntil().isAfter(now)) {
            throw locked(member, now);
        }
        if (member.getLoginLockedUntil() != null) member.resetLoginFailures();
        if (!passwordMatches(request, member)) {
            member.recordLoginFailure();
            int remainingAttempts = MAX_ATTEMPTS - member.getLoginFailures();
            if (remainingAttempts <= 0) {
                member.lockLoginUntil(now.plus(admin ? ADMIN_LOCK_DURATION : USER_LOCK_DURATION));
                throw locked(member, now);
            }
            throw new CustomException(AuthErrorCode.INVALID_CREDENTIALS,
                    admin ? Map.of("remainingAttempts", remainingAttempts) : null);
        }
        suspensionExpiry.restoreIfExpired(member);
        SessionService.requireActive(member);
        member.resetLoginFailures();
        return sessionService.create(member);
    }

    private boolean passwordMatches(LoginRequest request, Member member) {
        return member.getPassword() != null && passwordEncoder.matches(request.password(), member.getPassword());
    }

    private RetryAfterException locked(Member member, LocalDateTime now) {
        return new RetryAfterException(AuthErrorCode.LOGIN_LOCKED,
                (Duration.between(now, member.getLoginLockedUntil()).toMillis() + 999) / 1000);
    }
}
