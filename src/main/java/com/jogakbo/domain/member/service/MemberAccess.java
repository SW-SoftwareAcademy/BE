package com.jogakbo.domain.member.service;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class MemberAccess {
    private final MemberRepository members;

    public Member findFan(Long memberId) {
        return requireFan(members.findById(memberId));
    }

    public Member lockFan(Long memberId) {
        return requireFan(members.findLockedById(memberId));
    }

    private Member requireFan(Optional<Member> result) {
        Member member = result.orElseThrow(() -> new CustomException(GlobalErrorCode.AUTHENTICATION_REQUIRED));
        if (member.getRole() != MemberRole.USER || member.getMemberType() != MemberType.FAN
                || member.getStatus() != MemberStatus.ACTIVE) {
            throw new CustomException(GlobalErrorCode.ACCESS_DENIED);
        }
        return member;
    }
}
