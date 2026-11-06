package com.jogakbo.domain.auth.dto;

import com.jogakbo.domain.member.entity.Member;

public record GoogleLoginResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        Long memberId,
        String email,
        String nickname,
        boolean newMember
) {
    public static GoogleLoginResponse of(
            String accessToken,
            long expiresInSeconds,
            Member member,
            boolean newMember
    ) {
        return new GoogleLoginResponse(
                accessToken,
                "Bearer",
                expiresInSeconds,
                member.getId(),
                member.getEmail(),
                member.getNickname(),
                newMember
        );
    }
}
