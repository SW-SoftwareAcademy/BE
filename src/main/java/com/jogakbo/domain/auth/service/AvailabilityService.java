package com.jogakbo.domain.auth.service;

import com.jogakbo.domain.artist.service.ArtistNames;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AvailabilityService {
    private final MemberRepository memberRepository;
    private final ArtistNames artistNames;

    public NameAvailability checkName(MemberType memberType, String value) {
        String name = SignupNames.normalize(value, memberType);
        boolean taken = memberType == MemberType.ARTIST ? artistNames.isTaken(name)
                : memberRepository.existsByMemberTypeAndNameKey(memberType, SignupNames.key(name));
        return new NameAvailability(memberType, name, !taken);
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "NameAvailability")
    public record NameAvailability(MemberType memberType, String name, boolean available) {}
}
