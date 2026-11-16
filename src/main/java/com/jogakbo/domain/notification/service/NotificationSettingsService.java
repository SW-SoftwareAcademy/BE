package com.jogakbo.domain.notification.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.notification.dto.request.NotificationSettingsRequest.Changes;
import com.jogakbo.domain.notification.dto.response.NotificationSettingsResponse;
import com.jogakbo.domain.notification.entity.NotificationSettings;
import com.jogakbo.domain.notification.repository.NotificationSettingsRepository;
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
    private final NotificationSettingsRepository settings;
    private final TermsService terms;

    @Transactional(readOnly = true)
    public NotificationSettingsResponse get(Long memberId) {
        members.findFan(memberId);
        return NotificationSettingsResponse.from(findOrDefault(memberId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public NotificationSettingsResponse update(Long memberId, Changes changes) {
        members.lockFan(memberId);
        NotificationSettings current = findOrDefault(memberId);
        current.update(changes.paymentAlert(), changes.deadlineAlert(), changes.newProjectAlert(),
                changes.productionUpdateAlert(), changes.marketingAlert(), LocalDateTime.now());
        return NotificationSettingsResponse.from(settings.save(current));
    }

    NotificationSettings findOrDefault(Long memberId) {
        return settings.findById(memberId).orElseGet(() ->
                new NotificationSettings(memberId, terms.findSignupMarketingAgreedAt(memberId).orElse(null)));
    }
}
