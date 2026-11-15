package com.jogakbo.domain.member.service;

import com.jogakbo.domain.member.dto.response.MemberMeResponse;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.global.exception.GlobalErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MemberProfileService {
    private final MemberRepository members;

    @Transactional(readOnly = true)
    public MemberMeResponse getMe(Long memberId) {
        return MemberMeResponse.from(requireFan(members.findById(memberId)));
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
