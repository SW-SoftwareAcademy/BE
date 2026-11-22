package com.jogakbo.domain.ranking;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

record RankingWindow(long key, LocalDate start, LocalDate endExclusive, LocalDateTime from, LocalDateTime until) {
    static final String SEOUL = "Asia/Seoul";
    private static final ZoneId CALENDAR = ZoneId.of(SEOUL);

    static RankingWindow artist(Instant now) {
        LocalDate monday = now.atZone(CALENDAR).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate start = monday.minusWeeks(1);
        Instant boundary = monday.atStartOfDay(CALENDAR).toInstant();
        return new RankingWindow(boundary.getEpochSecond(), start, monday, timestamp(start), timestamp(monday));
    }

    static LocalDateTime timestamp(LocalDate day) {
        return LocalDateTime.ofInstant(day.atStartOfDay(CALENDAR).toInstant(), ZoneId.systemDefault());
    }
}
