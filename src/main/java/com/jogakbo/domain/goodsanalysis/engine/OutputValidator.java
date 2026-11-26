package com.jogakbo.domain.goodsanalysis.engine;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GPT 출력 검증. data-processor/reference/build_prompt.py의 validate, validate_precheck를 옮겼다.
 * 오류 목록이 비면 통과다. 서버는 오류가 있으면 한 번 다시 생성하고, 그래도 실패면 AI_OUTPUT_INVALID로 끝낸다.
 */
public final class OutputValidator {
    private OutputValidator() {}

    static final List<String> BANNED = List.of("판매량", "매출", "잘 팔", "팔릴 거", "예상 판매", "판매 예측", "따라 하", "따라하", "베끼", "AI로", "생성형");
    static final List<String> INTRO_BANNED = List.of("%", "인기", "人気", "popular", "best", "No.1", "1위");
    private static final Pattern PCT = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*%(p?)", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern SENTENCE = Pattern.compile("(?<=[.!?。])\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern KANA = Pattern.compile("[\\u3040-\\u30ff]");

    public static List<String> validate(JsonNode out, PromptBuilder.Built built, ReferenceData ref) {
        List<String> errors = new ArrayList<>();
        var passed = built.passed();
        List<String> exp = built.highlights().stream().map(x -> x.hit().id()).toList();
        List<String> got = new ArrayList<>();
        out.path("highlights").forEach(h -> got.add(h.path("itemId").isTextual() ? h.path("itemId").asText() : null));
        if (!got.equals(exp)) errors.add("highlights: 항목 순서·개수가 다름 (기대 " + exp + ", 받음 " + got + ")");
        for (JsonNode h : out.path("highlights")) {
            String id = h.path("itemId").asText();
            String text = h.path("text").asText("");
            checkNumbers(text, List.of(id), passed, "highlights[" + id + "]", errors);
            checkBanned(text, "highlights", errors, BANNED);
            if (sentenceCount(text) > 2) errors.add("highlights[" + id + "]: 두 문장 초과");
        }
        String planning = out.path("planning").asText("");
        if (PCT.matcher(planning).find()) errors.add("planning: 수치를 넣으면 안 됨");
        checkBanned(planning, "planning", errors, BANNED);
        Map<String, JsonNode> advices = new LinkedHashMap<>();
        out.path("conceptAdvices").forEach(a -> advices.put(a.path("countryCode").asText(), a));
        if (!advices.keySet().equals(built.countries().keySet())) {
            errors.add("conceptAdvices: 나라가 다름 (기대 " + new TreeSet<>(built.countries().keySet()) + ", 받음 " + new TreeSet<>(advices.keySet()) + ")");
        }
        Set<String> covered = new HashSet<>(exp);
        advices.forEach((code, a) -> {
            Set<String> own = new HashSet<>();
            built.countries().getOrDefault(code, List.of()).forEach(h -> own.add(h.id()));
            List<String> used = new ArrayList<>();
            a.path("usedIds").forEach(i -> used.add(i.asText()));
            List<String> bad = used.stream().filter(i -> !own.contains(i)).toList();
            if (!bad.isEmpty()) errors.add("conceptAdvices[" + code + "]: 넘기지 않은 id " + bad);
            String text = a.path("text").asText("");
            checkNumbers(text, used, passed, "conceptAdvices[" + code + "]", errors);
            checkBanned(text, "conceptAdvices[" + code + "]", errors, BANNED);
            if (sentenceCount(text) > 3) errors.add("conceptAdvices[" + code + "]: 세 문장 초과");
            boolean hasNote = built.countries().getOrDefault(code, List.of()).stream().anyMatch(h -> Hit.NOTE.equals(h.level()));
            if (hasNote && !text.contains("참고")) errors.add("conceptAdvices[" + code + "]: 참고 수치라고 말하지 않음");
            covered.addAll(used);
        });
        List<String> missing = new ArrayList<>();
        built.countries().values().forEach(items -> items.stream()
                .filter(h -> Hit.CAUTION.equals(h.level()) && !covered.contains(h.id())).forEach(h -> missing.add(h.id())));
        if (!missing.isEmpty()) errors.add("주의 항목을 다루지 않음: " + missing);
        JsonNode motif = out.path("culturalMotif");
        if (motif.isObject()) {
            String pid = motif.path("patternId").asText();
            if (ref.pattern(pid) == null) errors.add("culturalMotif: 사전에 없는 문양 id " + pid);
            checkBanned(motif.path("suggestion").asText(""), "culturalMotif", errors, BANNED);
        }
        JsonNode intro = out.path("introTexts");
        for (String lang : List.of("ja", "en")) {
            boolean want = built.languages().contains(lang);
            String text = intro.path(lang).isTextual() ? intro.path(lang).asText() : null;
            boolean present = text != null && !text.isEmpty();
            if (want && !present) errors.add("introTexts." + lang + ": 필요한 언어가 비어 있음");
            if (!want && present) errors.add("introTexts." + lang + ": 고르지 않은 나라의 언어");
            if (present) {
                checkBanned(text, "introTexts." + lang, errors, INTRO_BANNED);
                if (lang.equals("ja") && !KANA.matcher(text).find()) errors.add("introTexts.ja: 일본어(가나)가 없음");
                if (text.codePointCount(0, text.length()) > 120) errors.add("introTexts." + lang + ": 120자 초과");
            }
        }
        errors.addAll(QualityValidator.validate(out, built.plan()));
        return errors;
    }

    public static List<String> validatePrecheck(JsonNode out, Plan plan, boolean targetGiven) {
        List<String> errors = new ArrayList<>(ScopeGate.validate(out, plan));
        JsonNode s = out.path("screening");
        if (!Set.of("GOODS_PLAN", "OFF_TOPIC", "NONSENSE").contains(s.path("relevance").asText())
                || !s.path("injection").isBoolean() || !s.path("reason").isTextual() || s.path("reason").asText().isBlank()) {
            errors.add("screening: 판정이나 사유가 올바르지 않음");
        }
        JsonNode r = out.path("rights");
        boolean flagged = r.path("flagged").asBoolean(false);
        boolean hasMentions = r.path("mentions").isArray() && !r.path("mentions").isEmpty();
        boolean hasNotice = r.path("notice").isTextual() && !r.path("notice").asText().isEmpty();
        String source = String.join(" ", plan.name(), plan.description(), plan.concept() == null ? "" : plan.concept());
        if (flagged && (!hasMentions || !hasNotice)) errors.add("rights: flagged인데 mentions나 notice가 비어 있음");
        if (!flagged && (hasMentions || hasNotice)) errors.add("rights: flagged=false인데 mentions나 notice가 있음");
        for (JsonNode m : r.path("mentions")) {
            if (!source.contains(m.path("text").asText())) errors.add("rights: 입력에 없는 이름 '" + m.path("text").asText() + "'(지어낸 이름)");
        }
        JsonNode t = out.path("inferredTarget");
        boolean inferred = t.isObject();
        if (targetGiven && inferred) errors.add("inferredTarget: 작가가 타깃을 넣었는데 추정함");
        if (!targetGiven && !inferred && "IN_SCOPE".equals(out.path("scope").path("decision").asText()) && "GOODS_PLAN".equals(s.path("relevance").asText())) errors.add("inferredTarget: 타깃이 비었는데 추정하지 않음");
        if (inferred && (t.path("ageGroups").size() < 1 || t.path("ageGroups").size() > 2)) errors.add("inferredTarget: 나이대는 1~2개");
        return errors;
    }

    static Set<Double> allowedNumbers(List<String> ids, Map<String, PromptBuilder.CountryHit> passed) {
        Set<Double> vals = new HashSet<>();
        for (String i : ids) {
            var x = passed.get(i);
            if (x == null || x.hit().evidence() == null) continue;
            Hit.Evidence e = x.hit().evidence();
            List<Double> base = new ArrayList<>();
            if (e.value() != null) base.add(e.value().doubleValue());
            if (e.compare() != null) e.compare().values().forEach(v -> { if (v != null) base.add(v.doubleValue()); });
            base.forEach(v -> vals.add(PyFormat.round(v, 1)));
            for (double a : base) for (double b : base) if (a != b) vals.add(PyFormat.round(Math.abs(a - b), 1));
        }
        return vals;
    }

    static void checkNumbers(String text, List<String> ids, Map<String, PromptBuilder.CountryHit> passed, String where, List<String> errors) {
        Set<Double> ok = allowedNumbers(ids, passed);
        Matcher m = PCT.matcher(text);
        while (m.find()) {
            String num = m.group(1);
            if (!ok.contains(PyFormat.round(Double.parseDouble(num), 1))) {
                errors.add(where + ": 근거에 없는 숫자 " + num + "% (쓸 수 있는 값 " + new TreeSet<>(ok) + ")");
            }
        }
    }

    static void checkBanned(String text, String where, List<String> errors, List<String> words) {
        for (String w : words) if (text.contains(w)) errors.add(where + ": 금지 표현 '" + w + "'");
    }

    static int sentenceCount(String text) {
        String t = text.strip();
        if (t.isEmpty()) return 0;
        return (int) Arrays.stream(SENTENCE.split(t)).filter(s -> !s.isEmpty()).count();
    }
}
