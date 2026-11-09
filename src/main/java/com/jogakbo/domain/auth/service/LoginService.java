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

@Service
@RequiredArgsConstructor
public class LoginService {
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;

    @Transactional(noRollbackFor = CustomException.class)
    public SessionResponse login(LoginRequest request, boolean admin) {
        Member member = memberRepository.findLockedByEmail(request.email())
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_CREDENTIALS));
        LocalDateTime now = LocalDateTime.now();
        if (member.getLoginLockedUntil() != null && member.getLoginLockedUntil().isAfter(now)) {
            throw locked(member, now);
        }
        if (member.getLoginLockedUntil() != null) member.resetLoginFailures();
        boolean roleMatches = admin ? member.getRole() == MemberRole.ADMIN : member.getRole() == MemberRole.USER;
        if (member.getPassword() == null || !passwordEncoder.matches(request.password(), member.getPassword())
                || !roleMatches) {
            member.recordLoginFailure(now);
            if (member.getLoginLockedUntil() != null) throw locked(member, now);
            throw new CustomException(AuthErrorCode.INVALID_CREDENTIALS);
        }
        SessionService.requireActive(member);
        member.resetLoginFailures();
        return sessionService.create(member);
    }

    private RetryAfterException locked(Member member, LocalDateTime now) {
        return new RetryAfterException(AuthErrorCode.LOGIN_LOCKED,
                (Duration.between(now, member.getLoginLockedUntil()).toMillis() + 999) / 1000);
    }
}

