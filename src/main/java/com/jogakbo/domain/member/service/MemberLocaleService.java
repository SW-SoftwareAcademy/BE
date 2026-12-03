package com.jogakbo.domain.member.service;

import com.jogakbo.domain.member.dto.request.MemberLocaleUpdateRequest;
import com.jogakbo.domain.member.dto.response.MemberLocaleResponse;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.exception.MemberErrorCode;
import com.jogakbo.global.exception.CustomException;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import org.springframework.transaction.annotation.Isolation;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberLocaleService {
    private final MemberAccess memberAccess;
    private final ParticipationRepository participations;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MemberLocaleResponse update(Long memberId, MemberLocaleUpdateRequest request) {
        Member member = memberAccess.lockUser(memberId);
        if (request.countryCode() != null) {
            String country = MemberAddressService.normalizeCountry(request.countryCode());
            if (!country.equals(member.getCountryCode())) {
                long active = participations.countByMemberIdAndStatusIn(memberId, ParticipationStatus.ACTIVE);
                if (active > 0) {
                    throw new CustomException(MemberErrorCode.COUNTRY_CHANGE_UNAVAILABLE,
                            Map.of("activeParticipationCount", active));
                }
                member.updateCountryCode(country);
            }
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
