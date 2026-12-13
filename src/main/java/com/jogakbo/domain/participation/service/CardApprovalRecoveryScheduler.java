package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Profile("!test")
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.portone.approval-recovery-enabled", havingValue = "true", matchIfMissing = true)
public class CardApprovalRecoveryScheduler {
    private final ParticipationPaymentRepository payments;
    private final CardCheckoutService checkout;
    private long afterId;

    @Scheduled(scheduler = "cardApprovalRecoveryTaskScheduler",
            initialDelayString = "${app.portone.approval-recovery-delay-ms:30000}",
            fixedDelayString = "${app.portone.approval-recovery-delay-ms:30000}")
    public void recover() {
        var ids = payments.findApprovalRecoveryCandidates(afterId, PageRequest.of(0, 50));
        if (ids.isEmpty()) {
            afterId = 0;
            return;
        }
        for (Long id : ids) {
            try {
                if (checkout.recoverApprovedPayment(id)) log.info("카드 승인 재확인 완료. paymentId={}", id);
            } catch (RuntimeException exception) {
                log.warn("카드 승인 재확인 보류. paymentId={}, error={}", id, exception.getClass().getSimpleName());
            }
            afterId = id;
        }
    }
}
