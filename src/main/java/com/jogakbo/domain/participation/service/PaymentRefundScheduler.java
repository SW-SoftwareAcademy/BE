package com.jogakbo.domain.participation.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.refunds.scheduling-enabled", havingValue = "true", matchIfMissing = true)
public class PaymentRefundScheduler {
    private final PaymentRefundProcessor processor;

    @Scheduled(initialDelayString = "${app.refunds.initial-delay-ms:60000}", fixedDelayString = "${app.refunds.delay-ms:30000}")
    public void run() {
        processor.processDue();
    }
}
