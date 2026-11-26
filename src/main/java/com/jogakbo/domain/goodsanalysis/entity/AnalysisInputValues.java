package com.jogakbo.domain.goodsanalysis.entity;

import java.util.List;

/** 조각비책 입력값 허용 목록(A15). 작품 장르 칩 목록은 Q-006 미정이라 노션 제안값을 그대로 쓴다. */
public final class AnalysisInputValues {
    private AnalysisInputValues() {}

    public static final List<String> GOODS_TYPES = List.of("KEYRING", "STICKER", "POSTCARD", "ACRYLIC_STAND", "OTHER");
    public static final List<String> CONTENT_GENRES = List.of("ORIGINAL_CHARACTER", "KPOP", "DRAMA_FILM", "WEBTOON_ANIMATION",
            "GAME", "TRADITIONAL", "K_LIFESTYLE", "OTHER");
    public static final List<String> COUNTRIES = List.of("JP", "US", "PH");
    public static final List<String> AGE_GROUPS = List.of("AGE_10S", "AGE_20S", "AGE_30S", "AGE_40S", "AGE_50S");
    public static final List<String> GENDERS = List.of("FEMALE", "MALE");
    public static final int GENRES_MAX = 3;
    public static final int COUNTRIES_MAX = 3;
}
