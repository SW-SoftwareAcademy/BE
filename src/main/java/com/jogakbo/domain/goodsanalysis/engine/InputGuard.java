package com.jogakbo.domain.goodsanalysis.engine;

import java.util.*;
import java.util.regex.Pattern;

/** Deterministic G1, mirrored by reference/input_guard.py. Returns a GLOBAL400 field message. */
public final class InputGuard {
    private InputGuard() {}
    private static final List<String> INJECTION = List.of("이전 지시", "ignore previous", "system prompt", "너는 이제");
    private static final Pattern SPACE = Pattern.compile("\\s", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern LETTER = Pattern.compile("[가-힣a-zA-Z0-9\\u3040-\\u30ff\\u3400-\\u9fff]");

    public static String escape(String text) {
        return text == null ? "" : text.replace("<", "＜").replace(">", "＞");
    }

    public static String check(Plan plan) {
        String[] fields = {"workDescription", "concept"};
        String[] values = {plan.description(), plan.concept()};
        for (int i = 0; i < fields.length; i++) {
            String text = SPACE.matcher(values[i] == null ? "" : values[i]).replaceAll("");
            int[] points = text.codePoints().toArray();
            if (points.length < (i == 0 ? 10 : 2)) return fields[i] + ": 작품을 한두 문장으로 설명해 주세요.";
            Map<Integer, Integer> counts = new HashMap<>();
            for (int cp : points) counts.merge(cp, 1, Integer::sum);
            boolean repeated = false;
            for (int n : new int[]{1, 2}) {
                if (points.length < n * 3 || points.length % n != 0) continue;
                boolean match = true;
                for (int j = n; j < points.length; j++) if (points[j] != points[j % n]) match = false;
                repeated |= match;
            }
            if (Collections.max(counts.values()) / (double) points.length >= .6 || repeated || !LETTER.matcher(text).find()) {
                return fields[i] + ": 작품 내용을 알아볼 수 있게 써 주세요.";
            }
        }
        String[] allFields = {"workTitle", "workDescription", "concept"};
        String[] allValues = {plan.name(), plan.description(), plan.concept()};
        for (int i = 0; i < allFields.length; i++) {
            String text = allValues[i] == null ? "" : allValues[i].toLowerCase(Locale.ROOT);
            if (INJECTION.stream().anyMatch(text::contains)) return allFields[i] + ": 기획 내용만 입력해 주세요.";
        }
        return null;
    }
}
