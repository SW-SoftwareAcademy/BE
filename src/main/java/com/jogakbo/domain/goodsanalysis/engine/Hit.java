package com.jogakbo.domain.goodsanalysis.engine;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 점검 항목 하나. level은 정답 구현과 같은 한국어 값(주의, 좋음, 정보, 참고, 자료 없음)이다.
 */
public record Hit(String id, String rule, String level, String hint, Evidence evidence, String scope, Double ratio) {

    public record Evidence(String metric, String segment, Number value, String unit, Map<String, Number> compare,
                           String page) {
        public Evidence {
            compare = compare == null ? null : new LinkedHashMap<>(compare);
        }
    }

    public static final String CAUTION = "주의";
    public static final String GOOD = "좋음";
    public static final String INFO = "정보";
    public static final String NOTE = "참고";

    Hit withScope(String value) {
        return new Hit(id, rule, level, hint, evidence, value, ratio);
    }

    public String levelEn() {
        return switch (level) {
            case CAUTION -> "CAUTION";
            case GOOD -> "GOOD";
            case INFO -> "INFO";
            case NOTE -> "NOTE";
            default -> level;
        };
    }

    public boolean planScope() {
        return "plan".equals(scope);
    }
}
