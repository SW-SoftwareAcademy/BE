package com.jogakbo.domain.ranking.service;

import com.jogakbo.domain.ranking.entity.RankingMode;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

record RankingWindow(long key, LocalDate start, LocalDate endExclusive, LocalDateTime from, LocalDateTime until) {
    static final String SEOUL = "Asia/Seoul";
    private static final ZoneId CALENDAR = ZoneId.of(SEOUL);
    private static final long REALTIME_INTERVAL_SECONDS = 300;

    static RankingWindow forMode(RankingMode mode, Instant now) {
        LocalDate today = now.atZone(CALENDAR).toLocalDate();
        return switch (mode) {
            case FOLLOWER_GROWTH, BOARDING, NEW_ARTIST -> artist(today);
            case REALTIME -> {
                long key = Math.floorDiv(now.getEpochSecond(), REALTIME_INTERVAL_SECONDS) * REALTIME_INTERVAL_SECONDS;
                yield new RankingWindow(key, today, today.plusDays(1), timestamp(today), localTime(now));
            }
            case WEEKLY -> closedDays(today, 7);
            case MONTHLY -> closedDays(today, 30);
        };
    }

    private static RankingWindow artist(LocalDate today) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return closedDays(monday, 7);
    }

    private static RankingWindow closedDays(LocalDate end, int days) {
        LocalDate start = end.minusDays(days);
        long key = end.atStartOfDay(CALENDAR).toEpochSecond();
        return new RankingWindow(key, start, end, timestamp(start), timestamp(end));
    }

    static LocalDateTime timestamp(LocalDate day) {
        return localTime(day.atStartOfDay(CALENDAR).toInstant());
    }

    static LocalDateTime localTime(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneId.systemDefault());
    }
}
