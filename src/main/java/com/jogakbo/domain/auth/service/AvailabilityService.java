package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AvailabilityService {
    private final MemberRepository memberRepository;
    private final RejoinRestrictionService rejoinRestrictions;

    public EmailAvailability checkEmail(String email) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        return new EmailAvailability(normalized, !memberRepository.existsByEmail(normalized)
                && !rejoinRestrictions.isRestricted(normalized, null));
    }

    public NameAvailability checkNickname(String nickname) {
        String name = SignupNames.normalize(nickname, MemberType.FAN);
        return new NameAvailability(name, !memberRepository.existsByMemberTypeAndNameKey(MemberType.FAN, SignupNames.key(name)));
    }

    public ArtistNameAvailability checkArtistName(String artistName) {
        String name = SignupNames.normalize(artistName, MemberType.ARTIST);
        return new ArtistNameAvailability(name, !memberRepository.existsByMemberTypeAndNameKey(MemberType.ARTIST, SignupNames.key(name)));
    }

    public record EmailAvailability(String email, boolean available) {}
    public record NameAvailability(String nickname, boolean available) {}
    public record ArtistNameAvailability(String artistName, boolean available) {}
}

