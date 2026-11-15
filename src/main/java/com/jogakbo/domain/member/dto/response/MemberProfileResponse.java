package com.jogakbo.domain.member.dto.response;

import com.jogakbo.domain.member.entity.AgeGroup;
import com.jogakbo.domain.member.entity.Member;

public record MemberProfileResponse(Long memberId, String nickname, String profileImageUrl, AgeGroup ageGroup) {
    public static MemberProfileResponse from(Member member, String profileImageUrl) {
        return new MemberProfileResponse(member.getId(), member.getNickname(), profileImageUrl, member.getAgeGroup());
    }
}
