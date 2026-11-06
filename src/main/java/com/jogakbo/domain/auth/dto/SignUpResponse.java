package com.jogakbo.domain.auth.dto;

import com.jogakbo.domain.member.entity.Member;

public record SignUpResponse(
        Long memberId,
        String email,
        String nickname,
        boolean emailVerified
) {
    public static SignUpResponse from(Member member) {
        return new SignUpResponse(
                member.getId(),
                member.getEmail(),
                member.getNickname(),
                member.isEmailVerified()
        );
    }
}
