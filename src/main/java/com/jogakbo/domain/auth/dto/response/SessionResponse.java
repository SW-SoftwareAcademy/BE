package com.jogakbo.domain.auth.dto.response;

import com.jogakbo.domain.member.entity.Member;

public record SessionResponse(
        String accessToken, String refreshToken, String tokenType,
        long expiresInSeconds, long refreshExpiresInSeconds, MemberInfo member
) {
    public record MemberInfo(Long memberId, String email, String memberType,
                             String displayName, String role, String artistStatus) {
        public static MemberInfo from(Member member) {
            return new MemberInfo(member.getId(), member.getEmail(),
                    member.getRole().name().equals("ADMIN") ? null : member.getMemberType().name(),
                    member.getNickname(), member.getRole().name(),
                    member.getArtistStatus() == null ? null : member.getArtistStatus().name());
        }
    }
}

