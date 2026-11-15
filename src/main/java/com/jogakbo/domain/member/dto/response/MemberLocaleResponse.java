package com.jogakbo.domain.member.dto.response;

import com.jogakbo.domain.member.entity.Member;

public record MemberLocaleResponse(String countryCode, String preferredLanguage, String displayCurrency) {
    public static MemberLocaleResponse from(Member member) {
        return new MemberLocaleResponse(member.getCountryCode(), member.getPreferredLanguage(),
                member.getDisplayCurrency());
    }
}
