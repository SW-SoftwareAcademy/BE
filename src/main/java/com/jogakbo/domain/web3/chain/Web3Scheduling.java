package com.jogakbo.domain.web3.chain;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** 느린 RPC가 기존 결제·마감 스케줄을 막지 않게 별도 실행기를 둔다. */
@Configuration @Profile("!test") @ConditionalOnProperty(name="WEB3_SYNC_ENABLED",havingValue="true")
public class Web3Scheduling {
    @Bean(name="taskScheduler") @ConditionalOnMissingBean(name="taskScheduler")
    public ThreadPoolTaskScheduler defaultScheduler(){return scheduler("scheduling-");}
    @Bean(name="web3SyncScheduler") @ConditionalOnMissingBean(name="web3SyncScheduler")
    public ThreadPoolTaskScheduler web3Scheduler(){return scheduler("web3-sync-");}
    private static ThreadPoolTaskScheduler scheduler(String prefix){
        var scheduler=new ThreadPoolTaskScheduler();scheduler.setPoolSize(1);scheduler.setThreadNamePrefix(prefix);
        scheduler.setDaemon(true);scheduler.setRemoveOnCancelPolicy(true);return scheduler;
    }
}
