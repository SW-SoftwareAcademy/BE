package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.web3.chain.Web3Settings;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j @Component @Profile("!test") @RequiredArgsConstructor
@ConditionalOnProperty(name="WEB3_SYNC_ENABLED",havingValue="true")
public class EscrowSyncScheduler {
    private final EscrowOrderRepository orders;
    private final EscrowSyncService sync;
    private long after;
    @Scheduled(fixedDelayString="${WEB3_SYNC_DELAY_MS:15000}",scheduler="web3SyncScheduler")
    public void poll() {
        var ids=orders.findPendingIds(after,PageRequest.of(0,50));
        if(ids.isEmpty()){after=0;return;}
        for(long id:ids) {
            try{sync.sync(id);}catch(RuntimeException failure){log.warn("체인 주문 동기화 보류: 내부 주문 ID {}",id);}
            after=id;
        }
    }
}
