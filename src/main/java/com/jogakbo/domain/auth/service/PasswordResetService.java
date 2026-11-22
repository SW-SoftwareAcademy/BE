package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.auth.dto.request.PasswordResetRequest;
import com.jogakbo.domain.auth.entity.PasswordResetToken;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.auth.exception.RetryAfterException;
import com.jogakbo.domain.auth.mail.PasswordResetSender;
import com.jogakbo.domain.auth.repository.PasswordResetTokenRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
@Slf4j
@RequiredArgsConstructor
public class PasswordResetService {
    private static final SendResponse REQUEST_ACCEPTED = new SendResponse(1800, 60);

    private final MemberRepository memberRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PasswordResetSender sender;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;

    @Transactional
    public SendResponse request(String email) {
        Member member = memberRepository.findLockedByEmail(email)
                .orElseThrow(() -> new CustomException(AuthErrorCode.EMAIL_NOT_FOUND));
        if (!allowsPasswordReset(member)) {
            return REQUEST_ACCEPTED;
        }
        if (member.getPassword() == null) throw new CustomException(AuthErrorCode.GOOGLE_ONLY_ACCOUNT);
        LocalDateTime now = LocalDateTime.now();
        if (member.getPasswordResetSentAt() != null && member.getPasswordResetSentAt().plusSeconds(60).isAfter(now)) {
            throw new RetryAfterException(AuthErrorCode.PASSWORD_RESET_RATE_LIMITED,
                    (Duration.between(now, member.getPasswordResetSentAt().plusSeconds(60)).toMillis() + 999) / 1000);
        }
        String raw = SecretTokens.generate();
        try {
            sender.send(email, raw);
        } catch (MailException exception) {
            log.error("비밀번호 재설정 메일 전송 실패: {}", exception.getClass().getSimpleName());
            throw new CustomException(AuthErrorCode.PASSWORD_RESET_SEND_FAILED);
        }
        tokenRepository.findAllByMemberIdAndConsumedAtIsNullAndInvalidatedAtIsNull(member.getId())
                .forEach(token -> token.invalidate(now));
        tokenRepository.save(PasswordResetToken.create(SecretTokens.hash(raw), member.getId(), now));
        member.recordPasswordResetSent(now);
        return REQUEST_ACCEPTED;
    }

    @Transactional(readOnly = true)
    public VerifyResponse verify(String raw) {
        PasswordResetToken token = requireValid(raw, LocalDateTime.now(), false);
        memberRepository.findById(token.getMemberId())
                .filter(PasswordResetService::allowsPasswordReset)
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_RESET_TOKEN));
        return new VerifyResponse(true, Math.max(0, Duration.between(LocalDateTime.now(), token.getExpiresAt()).toSeconds()));
    }

    @Transactional
    public ResetResponse reset(PasswordResetRequest request) {
        if (!request.password().equals(request.passwordConfirm())) throw new CustomException(AuthErrorCode.PASSWORD_MISMATCH);
        Long memberId = tokenRepository.findMemberIdByHash(SecretTokens.hash(request.token()))
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_RESET_TOKEN));
        Member member = memberRepository.findLockedById(memberId)
                .filter(PasswordResetService::allowsPasswordReset)
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_RESET_TOKEN));
        LocalDateTime now = LocalDateTime.now();
        PasswordResetToken token = requireValid(request.token(), now, true);
        if (passwordEncoder.matches(request.password(), member.getPassword())) {
            throw new CustomException(AuthErrorCode.PASSWORD_REUSED);
        }
        member.changePassword(passwordEncoder.encode(request.password()));
        token.consume(now);
        sessionService.revokeAll(member);
        return new ResetResponse(member.getEmail());
    }

    private PasswordResetToken requireValid(String raw, LocalDateTime now, boolean lock) {
        String hash = SecretTokens.hash(raw);
        PasswordResetToken token = (lock ? tokenRepository.findLockedByHash(hash) : tokenRepository.findById(hash))
                .filter(t -> t.getConsumedAt() == null && t.getInvalidatedAt() == null)
                .orElseThrow(() -> new CustomException(AuthErrorCode.INVALID_RESET_TOKEN));
        if (!token.getExpiresAt().isAfter(now)) throw new CustomException(AuthErrorCode.EXPIRED_RESET_TOKEN);
        return token;
    }

    private static boolean allowsPasswordReset(Member member) {
        return member.getStatus() != MemberStatus.WITHDRAWN;
    }

    public record SendResponse(long expiresInSeconds, long resendAfterSeconds) {}
    public record VerifyResponse(boolean valid, long expiresInSeconds) {}
    public record ResetResponse(String email) {}
}
