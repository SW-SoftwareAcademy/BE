package com.jogakbo.domain.member.service;

import com.jogakbo.domain.member.entity.ArtistStatus;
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
        return requireMember(members.findById(memberId), MemberType.FAN);
    }

    public Member lockFan(Long memberId) {
        return requireMember(members.findLockedById(memberId), MemberType.FAN);
    }

    public Member findArtist(Long memberId) {
        Member member = findUser(memberId);
        if (member.getArtistStatus() != ArtistStatus.APPROVED) {
            throw new CustomException(GlobalErrorCode.ACCESS_DENIED);
        }
        return member;
    }

    public Member findUser(Long memberId) {
        return requireUser(members.findById(memberId));
    }

    public Member lockUser(Long memberId) {
        return requireUser(members.findLockedById(memberId));
    }

    public Member findAdmin(Long memberId) {
        return requireAdmin(members.findById(memberId));
    }

    public Member lockAdmin(Long memberId) {
        return requireAdmin(members.findLockedById(memberId));
    }

    private Member requireAdmin(Optional<Member> result) {
        Member member = result
                .orElseThrow(() -> new CustomException(GlobalErrorCode.AUTHENTICATION_REQUIRED));
        if (member.getRole() != MemberRole.ADMIN || member.getStatus() != MemberStatus.ACTIVE) {
            throw new CustomException(GlobalErrorCode.ACCESS_DENIED);
        }
        return member;
    }

    private Member requireMember(Optional<Member> result, MemberType memberType) {
        Member member = requireUser(result);
        if (member.getMemberType() != memberType) {
            throw new CustomException(GlobalErrorCode.ACCESS_DENIED);
        }
        return member;
    }

    private static Member requireUser(Optional<Member> result) {
        Member member = result.orElseThrow(() -> new CustomException(GlobalErrorCode.AUTHENTICATION_REQUIRED));
        if (member.getRole() != MemberRole.USER || member.getStatus() != MemberStatus.ACTIVE) {
            throw new CustomException(GlobalErrorCode.ACCESS_DENIED);
        }
        return member;
    }
}
