package com.jogakbo.domain.member.service;

import com.jogakbo.domain.member.dto.request.MemberLocaleUpdateRequest;
import com.jogakbo.domain.member.dto.response.MemberLocaleResponse;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.exception.MemberErrorCode;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberLocaleService {
    private final MemberAccess memberAccess;

    @Transactional
    public MemberLocaleResponse update(Long memberId, MemberLocaleUpdateRequest request) {
        Member member = memberAccess.lockFan(memberId);
        if (request.countryCode() != null && !request.countryCode().equalsIgnoreCase(member.getCountryCode())) {
            throw new CustomException(MemberErrorCode.COUNTRY_CHANGE_UNAVAILABLE);
        }
        if (request.preferredLanguage() != null) {
            member.updatePreferredLanguage(request.preferredLanguage());
        }
        if (request.displayCurrency() != null) {
            member.updateDisplayCurrency(request.displayCurrency().name());
        }
        return MemberLocaleResponse.from(member);
    }
}
