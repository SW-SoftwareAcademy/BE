package com.jogakbo.domain.artist.service;

import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static com.jogakbo.domain.artist.dto.request.ArtistSearchRequest.Genre.*;
import static com.jogakbo.domain.artist.service.ArtistRecommendationPolicy.*;
import static org.assertj.core.api.Assertions.assertThat;

class ArtistRecommendationPolicyTest {
    @Test void emptyAndGenreLessHistoryHasNoTaste() {
        assertThat(taste(List.of())).isEmpty();
        assertThat(taste(List.of(new History(1,null,50),new History(2,"",2)))).isEmpty();
    }
    @Test void smoothsOneLikeAndSplitsMultipleGenres() {
        var result=taste(List.of(new History(1,"CHARACTER",1)));
        assertThat(result.get(CHARACTER)).isEqualTo(0.4);
        assertThat(result.get(KPOP)).isCloseTo(0.15,org.assertj.core.data.Offset.offset(1e-12));
        var split=taste(List.of(new History(1,"CHARACTER,KPOP",2)));
        assertThat(split.get(CHARACTER)).isEqualTo(split.get(KPOP));
        assertThat(split.values().stream().mapToDouble(Double::doubleValue).sum()).isEqualTo(1.0);
    }
    @Test void capsCombinedActionsPerArtistBeforeGenreDistribution() {
        var capped=taste(List.of(new History(1,"CHARACTER,WEBTOON",100),new History(1,"CHARACTER,WEBTOON",2),new History(2,"KPOP",3)));
        assertThat(capped).isEqualTo(taste(List.of(new History(1,"CHARACTER,WEBTOON",5),new History(2,"KPOP",3))));
        assertThat(capped.get(KPOP)).isGreaterThan(capped.get(CHARACTER));
    }
    @Test void dailyShuffleIsDeterministicBoundedAndDistributed() {
        LocalDate day=LocalDate.of(2026,11,26);
        long seed=dailySeed(17L,day);
        assertThat(seed).isEqualTo(dailySeed(17L,day)).isNotEqualTo(dailySeed(18L,day)).isNotEqualTo(dailySeed(17L,day.plusDays(1)));
        assertThat(dailySeed(null,day)).isEqualTo(dailySeed(0L,day));
        double[] buckets=new double[5];
        for(int id=1;id<=10000;id++) {
            double score=dailyScore(id,seed);
            assertThat(score).isBetween(0.0,5.0);
            buckets[Math.min(4,(int)score)]++;
        }
        for(double count:buckets)assertThat(count).isBetween(1950.0,2050.0);
        assertThat(dailyScore(Long.MAX_VALUE,seed)).isBetween(0.0,5.0);
    }
    @Test void clockCanBeFixedAndKstDayDoesNotFollowJvmTimezone() {
        var time=new ArtistQueryTime(Clock.fixed(Instant.parse("2026-11-25T15:00:00Z"),ZoneId.of("UTC")));
        assertThat(time.now().withZoneSameInstant(ZoneId.of("Asia/Seoul")).toLocalDate()).isEqualTo(LocalDate.of(2026,11,26));
    }
}
