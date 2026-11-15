package com.jogakbo.domain.member.dto.response;

import com.jogakbo.domain.member.entity.AgeGroup;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;

import java.time.LocalDateTime;

public record MemberMeResponse(Long memberId, String email, MemberType memberType, String nickname,
                               String profileImageUrl, AgeGroup ageGroup, String countryCode,
                               String preferredLanguage, LocalDateTime joinedAt, ArtistStatus artistStatus) {
    public static MemberMeResponse from(Member member) {
        return new MemberMeResponse(member.getId(), member.getEmail(), member.getMemberType(),
                member.getNickname(), null, member.getAgeGroup(), member.getCountryCode(),
                member.getPreferredLanguage(), member.getCreatedAt(), member.getArtistStatus());
    }
}
