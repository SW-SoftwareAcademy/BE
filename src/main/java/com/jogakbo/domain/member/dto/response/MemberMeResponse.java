package com.jogakbo.domain.member.dto.response;

import com.jogakbo.domain.member.entity.AgeGroup;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberAddress;
import com.jogakbo.domain.member.entity.MemberType;

import java.time.LocalDateTime;

public record MemberMeResponse(Long memberId, String email, MemberType memberType, String nickname,
                               String profileImageUrl, AgeGroup ageGroup, String countryCode,
                               String preferredLanguage, String displayCurrency, LocalDateTime joinedAt, ArtistStatus artistStatus,
                               DefaultAddress defaultAddress) {
    public static MemberMeResponse from(Member member, String profileImageUrl, DefaultAddress defaultAddress) {
        return new MemberMeResponse(member.getId(), member.getEmail(), member.getMemberType(),
                member.getNickname(), profileImageUrl, member.getAgeGroup(), member.getCountryCode(),
                member.getPreferredLanguage(), member.getDisplayCurrency(), member.getCreatedAt(),
                member.getArtistStatus(), defaultAddress);
    }

    public record DefaultAddress(Long addressId, String summary) {
        public static DefaultAddress from(MemberAddress address) {
            return new DefaultAddress(address.getId(), address.getAddress().lines()
                    .map(String::strip).filter(line -> !line.isEmpty())
                    .collect(java.util.stream.Collectors.joining(" ")));
        }
    }
}
