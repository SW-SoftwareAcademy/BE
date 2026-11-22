package com.jogakbo.domain.ranking.service;

import com.jogakbo.domain.ranking.entity.RankingMode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class RankingSchedulerTest {
    @Test
    void refreshesRemainingModesWhenOneFails() {
        RankingService rankings = mock(RankingService.class);
        doThrow(new IllegalStateException("test refresh failure")).when(rankings).refresh(RankingMode.BOARDING);
        var scheduler = new RankingScheduler(rankings);

        assertThatCode(scheduler::refreshRankings).doesNotThrowAnyException();

        for (RankingMode mode : RankingMode.values()) {
            verify(rankings).refresh(mode);
        }
    }
}
