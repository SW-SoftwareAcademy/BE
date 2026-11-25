package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.dto.request.NotificationSettingsRequest.Changes;
import com.jogakbo.domain.notification.dto.response.NotificationSettingsResponse;
import com.jogakbo.domain.notification.entity.NotificationSettings;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.terms.service.TermsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class NotificationSettingsService {
    private final MemberAccess members;
    private final MemberRepository memberRepository;
    private final TermsService terms;

    @Transactional(readOnly = true)
    public NotificationSettingsResponse get(Long memberId) {
        Member member = members.findUser(memberId);
        return NotificationSettingsResponse.from(member.getNotificationSettings(), marketingAgreedAt(member));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public NotificationSettingsResponse update(Long memberId, Changes changes) {
        Member member = members.lockUser(memberId);
        NotificationSettings current = member.getNotificationSettings();
        current.update(changes.paymentAlert(), changes.deadlineAlert(), changes.newProjectAlert(),
                changes.productionUpdateAlert(), changes.marketingAlert(), marketingAgreedAt(member) != null, LocalDateTime.now());
        return NotificationSettingsResponse.from(current, marketingAgreedAt(member));
    }

    Member memberPreferences(Long memberId) {
        return memberRepository.findById(memberId).orElseThrow();
    }

    LocalDateTime marketingAgreedAt(Member member) {
        NotificationSettings settings = member.getNotificationSettings();
        if (settings.getMarketingAgreedAt() != null || settings.getMarketingWithdrawnAt() != null) {
            return settings.getMarketingAgreedAt();
        }
        return terms.findSignupMarketingAgreedAt(member.getId()).orElse(null);
    }
}
