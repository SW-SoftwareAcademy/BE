package com.jogakbo.domain.ranking;

import com.jogakbo.global.exception.InvalidInputException;

public enum RankingMode {
    FOLLOWER_GROWTH, BOARDING, NEW_ARTIST;

    public static RankingMode artistCriterion(String value) {
        try {
            return valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new InvalidInputException("criteria: 지원하지 않는 랭킹 기준입니다.");
        }
    }
}
