package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.artist.service.ArtistNames;
import com.jogakbo.domain.auth.dto.response.SessionResponse;
import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.domain.member.entity.*;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.terms.dto.request.AgreementRequest;
import com.jogakbo.domain.terms.service.TermsService;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.InvalidInputException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class SignupService {
    private final MemberRepository memberRepository;
    private final TermsService termsService;
    private final SessionService sessionService;
    private final ArtistNames artistNames;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Member createMember(String email, String subject, String encodedPassword, MemberType type,
                               String nickname, String artistName, AgeGroup ageGroup, String countryCode,
                               String preferredLanguage, List<AgreementRequest> agreements) {
        String name = SignupNames.validate(type, nickname, artistName, ageGroup);
        if (countryCode == null || countryCode.isBlank()) {
            throw new InvalidInputException("countryCode: 현재 내 위치를 선택해야 합니다.");
        }
        if (memberRepository.existsByEmail(email) || (subject != null && memberRepository.findByGoogleSubject(subject).isPresent())) {
            throw new CustomException(AuthErrorCode.EMAIL_ALREADY_EXISTS);
        }
        if (type == MemberType.ARTIST) {
            artistNames.lockAndRequireAvailable(name, null);
        } else if (memberRepository.existsByMemberTypeAndNameKey(type, SignupNames.key(name))) {
            throw new CustomException(AuthErrorCode.NICKNAME_ALREADY_EXISTS);
        }
        Member member = subject == null
                ? Member.createLocal(email, encodedPassword, name, normalize(countryCode, true), normalize(preferredLanguage, false))
                : Member.createGoogle(email, subject, name, normalize(preferredLanguage, false));
        member.configureSignup(type, ageGroup);
        member.updateCountryCode(normalize(countryCode, true));
        try {
            memberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException exception) {
            // Do not query in the failed transaction. Classify the named DB unique constraint.
            String detail = exception.getMostSpecificCause().getMessage();
            if (detail != null && detail.toLowerCase(Locale.ROOT).contains("uk_members_type_name")) {
                throw new CustomException(nameConflict(type));
            }
            if (detail != null && (detail.toLowerCase(Locale.ROOT).contains("uk_members_email")
                    || detail.toLowerCase(Locale.ROOT).contains("google_subject"))) {
                throw new CustomException(AuthErrorCode.EMAIL_ALREADY_EXISTS);
            }
            throw exception;
        }
        termsService.accept(member.getId(), agreements);
        return member;
    }

    @Transactional
    public SessionResponse createSession(Member member) { return sessionService.create(member); }

    private AuthErrorCode nameConflict(MemberType type) {
        return type == MemberType.FAN ? AuthErrorCode.NICKNAME_ALREADY_EXISTS : AuthErrorCode.ARTIST_NAME_ALREADY_EXISTS;
    }

    private String normalize(String value, boolean upper) {
        return value == null ? null : upper ? value.toUpperCase(Locale.ROOT) : value.toLowerCase(Locale.ROOT);
    }
}
