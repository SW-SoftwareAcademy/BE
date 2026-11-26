package com.jogakbo.domain.goodsanalysis.engine;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import java.util.regex.Pattern;

/** Mirrors build_prompt.quality_errors; thresholds are versioned with the prompt. */
final class QualityValidator {
    private QualityValidator() {}
    private static final Pattern TOKEN = Pattern.compile("[가-힣a-zA-Z0-9\\u3040-\\u30ff\\u3400-\\u9fff]{2,}");
    private static final Pattern SPACE = Pattern.compile("\\s", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Set<String> STOP = Set.of("작품", "설명", "캐릭터", "굿즈", "콘셉트", "분위기", "느낌", "기획", "키링", "스티커", "엽서", "아크릴", "만든", "위한", "있는", "the", "and", "with");

    static List<String> validate(JsonNode out, Plan plan) {
        List<String> errors = new ArrayList<>();
        Set<String> tokens = new HashSet<>();
        var matcher = TOKEN.matcher((plan.name() + " " + plan.description() + " " + (plan.concept() == null ? "" : plan.concept())).toLowerCase(Locale.ROOT));
        while (matcher.find()) if (!STOP.contains(matcher.group())) tokens.add(matcher.group());
        List<JsonNode> advices = new ArrayList<>();
        out.path("conceptAdvices").forEach(advices::add);
        for (JsonNode a : advices) {
            String text = a.path("text").asText().toLowerCase(Locale.ROOT);
            if (!tokens.isEmpty() && tokens.stream().noneMatch(text::contains)) errors.add("quality: 작품 구체 요소 없음 " + a.path("countryCode").asText());
        }
        for (int i = 0; i < advices.size(); i++) for (int j = i + 1; j < advices.size(); j++) {
            Set<String> x = grams(advices.get(i).path("text").asText()), y = grams(advices.get(j).path("text").asText());
            Set<String> union = new HashSet<>(x); union.addAll(y);
            Set<String> intersection = new HashSet<>(x); intersection.retainAll(y);
            if (!union.isEmpty() && intersection.size() / (double) union.size() >= .6) errors.add("quality: 나라별 조언 중복 " + advices.get(i).path("countryCode").asText() + "/" + advices.get(j).path("countryCode").asText());
        }
        List<String> highlights = new ArrayList<>();
        out.path("highlights").forEach(h -> highlights.add(h.path("text").asText().strip()));
        if (new HashSet<>(highlights).size() != highlights.size()) errors.add("quality: 핵심 문장 중복");
        List<String> texts = new ArrayList<>(highlights);
        texts.add(out.path("planning").asText());
        advices.forEach(a -> texts.add(a.path("text").asText()));
        if (out.path("culturalMotif").isObject()) texts.add(out.path("culturalMotif").path("suggestion").asText());
        for (String text : texts) {
            if(plan.surveyGenres()!=null) {
                Map<String,String> labels=Map.of("music","한국 음악","drama","한국 드라마","film","한국 영화","webtoon","한국 웹툰","animation","한국 애니메이션","game","한국 게임");
                labels.forEach((genre,label)->{if(!plan.surveyGenres().contains(genre)&&text.contains(label)) errors.add("quality: 허용하지 않은 조사 장르 "+genre);});
            }
            if (Pattern.compile("[\\u3040-\\u30ff]").matcher(text).find()) errors.add("quality: 한국어 칸에 가나 포함");
            if (List.of("반드시 팔", "성공할", "확실히").stream().anyMatch(text::contains)) errors.add("quality: 단정 표현");
            List<String> sentences = Arrays.stream(text.strip().split("(?<=[.!?。])\\s+"))
                    .filter(s -> !s.isBlank()).map(s -> s.strip().replaceAll("[.!?。]+$", "")).toList();
            if (sentences.isEmpty() || sentences.stream().filter(s -> s.endsWith("요")).count() / (double) sentences.size() < .5) errors.add("quality: 해요체 비율 미달");
        }
        return errors;
    }

    private static Set<String> grams(String text) {
        int[] cp = SPACE.matcher(text.toLowerCase(Locale.ROOT)).replaceAll("").codePoints().toArray();
        Set<String> result = new HashSet<>();
        for (int i = 0; i + 2 < cp.length; i++) result.add(new String(cp, i, 3));
        return result;
    }
}
