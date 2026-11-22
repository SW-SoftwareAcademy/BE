package com.jogakbo.domain.ranking.entity;

import com.jogakbo.global.exception.InvalidInputException;

import java.util.Set;

public enum RankingMode {
    FOLLOWER_GROWTH, BOARDING, NEW_ARTIST, REALTIME, WEEKLY, MONTHLY;

    private static final Set<RankingMode> ARTIST_CRITERIA = Set.of(FOLLOWER_GROWTH, BOARDING, NEW_ARTIST);
    private static final Set<RankingMode> PROJECT_PERIODS = Set.of(REALTIME, WEEKLY, MONTHLY);

    public static RankingMode artistCriterion(String value) {
        return parse("criteria", value, ARTIST_CRITERIA);
    }

    public static RankingMode projectPeriod(String value) {
        return parse("period", value, PROJECT_PERIODS);
    }

    private static RankingMode parse(String field, String value, Set<RankingMode> allowed) {
        try {
            RankingMode mode = valueOf(value);
            if (allowed.contains(mode)) {
                return mode;
            }
        } catch (IllegalArgumentException ignored) {
            // Report invalid enum names and values from the other ranking endpoint together.
        }
        throw new InvalidInputException(field + ": 지원하지 않는 랭킹 값입니다.");
    }
}
