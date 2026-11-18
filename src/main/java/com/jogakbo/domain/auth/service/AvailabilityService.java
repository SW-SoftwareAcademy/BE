package com.jogakbo.domain.auth.service;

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

    public NameAvailability checkName(MemberType memberType, String value) {
        String name = SignupNames.normalize(value, memberType);
        return new NameAvailability(memberType, name,
                !memberRepository.existsByMemberTypeAndNameKey(memberType, SignupNames.key(name)));
    }

    public record NameAvailability(MemberType memberType, String name, boolean available) {}
}
