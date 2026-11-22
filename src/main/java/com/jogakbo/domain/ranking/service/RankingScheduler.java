package com.jogakbo.domain.ranking.service;

import com.jogakbo.domain.ranking.entity.RankingMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
@EnableScheduling
@RequiredArgsConstructor
@Slf4j
class RankingScheduler {
    private final RankingService rankings;

    @Scheduled(cron = "0 */5 * * * *", zone = RankingWindow.SEOUL)
    void refreshRankings() {
        for (RankingMode mode : RankingMode.values()) {
            try {
                rankings.refresh(mode);
            } catch (RuntimeException exception) {
                log.warn("랭킹 갱신 실패 ({})", mode, exception);
            }
        }
    }
}
