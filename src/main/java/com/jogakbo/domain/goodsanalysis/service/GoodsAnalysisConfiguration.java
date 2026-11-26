package com.jogakbo.domain.goodsanalysis.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.goodsanalysis.engine.ReferenceData;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Configuration(proxyBeanMethods = false)
class GoodsAnalysisConfiguration {
    /** 공공데이터 가공 JSON과 프롬프트 원문. 시작할 때 한 번 읽는 불변 객체다. */
    @Bean
    ReferenceData goodsAnalysisReferenceData(ObjectMapper json) {
        return ReferenceData.load(json);
    }

    /** GPT 호출은 길게(최대 수십 초) 걸리므로 다른 비동기 작업과 나눈다. 크기는 DEC-043. */
    @Bean(name = "goodsAnalysisExecutor", defaultCandidate = false)
    ThreadPoolTaskExecutor goodsAnalysisExecutor(@Value("${app.goods-analysis.executor-threads:2}") int threads,
                                                 @Value("${app.goods-analysis.executor-queue:32}") int queue) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(threads);
        executor.setMaxPoolSize(threads);
        executor.setQueueCapacity(queue);
        executor.setThreadNamePrefix("goods-analysis-");
        return executor;
    }

    @Component
    @Profile("!test")
    @EnableScheduling
    @RequiredArgsConstructor
    @ConditionalOnProperty(name = "app.goods-analysis.scheduling-enabled", havingValue = "true", matchIfMissing = true)
    static class StaleSweeper {
        private final GoodsAnalysisRunner runner;

        @Scheduled(fixedDelayString = "${app.goods-analysis.stale-sweep-delay-ms:60000}")
        void sweep() {
            runner.failStale(LocalDateTime.now());
        }
    }
}
