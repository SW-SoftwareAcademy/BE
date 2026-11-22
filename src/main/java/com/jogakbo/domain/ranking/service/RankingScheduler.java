package com.jogakbo.domain.ranking.service;

import com.jogakbo.domain.ranking.entity.RankingMode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
@EnableScheduling
@RequiredArgsConstructor
class RankingScheduler {
    private final RankingService rankings;

    @Scheduled(cron = "0 */5 * * * *", zone = RankingWindow.SEOUL)
    void refreshRankings() {
        for (RankingMode mode : RankingMode.values()) {
            rankings.refresh(mode);
        }
    }
}
