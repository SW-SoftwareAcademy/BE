package com.jogakbo.domain.web3.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 배송 도착 후 구매확정 기간이 지난 주문의 자동 정산. 체인 거래를 스스로 보내므로 WEB3_AUTO_CONFIRM_ENABLED=true 로
 * 켠 서버에서만 돈다. 상태 · 정산 반영은 이벤트 동기화가 한다.
 */
@Slf4j @Component @Profile("!test") @RequiredArgsConstructor
@ConditionalOnProperty(name = {"WEB3_SYNC_ENABLED", "WEB3_AUTO_CONFIRM_ENABLED"}, havingValue = "true")
public class EscrowAutoConfirmScheduler {
    private final EscrowOperatorService operations;
    private long after;

    @Scheduled(fixedDelayString = "${WEB3_AUTO_CONFIRM_DELAY_MS:60000}", scheduler = "web3SyncScheduler")
    public void release() {
        try {
            after = operations.releaseDue(after);
        } catch (RuntimeException failure) {
            log.warn("자동 구매확정 대상을 확인하지 못했습니다.");
        }
    }
}
