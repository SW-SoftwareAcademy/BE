package com.jogakbo.domain.goodsanalysis.engine;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.*;

/**
 * 조각비책 점검 규칙 R0~R17. data-processor/reference/check_rules.py를 그대로 옮겼다.
 * 기준값과 연결표를 바꾸려면 Python 정답 코드와 함께 바꾸고 기대값(export_java_fixtures.py)을 다시 뽑는다.
 */
public final class CheckRules {
    private CheckRules() {}
    private static List<String> scopedGenres(Plan plan, String chip) {
        List<String> g=GENRE_MAP.get(chip);
        return g==null||plan.surveyGenres()==null?g:g.stream().filter(plan.surveyGenres()::contains).toList();
    }

    // 기준값(초안). 테스트 입력으로 돌려 보고 조정한다.
    static final double CHAR_DIFF = 5.0;
    static final double INTENT_LOW = 30.0, INTENT_HIGH = 60.0;
    static final double UNKNOWN_LOW = 30.0, UNKNOWN_HIGH = 45.0;
    static final double TRAD_LOW = 30.0, TRAD_HIGH = 60.0;
    static final double MEDIA_HIGH = 25.0;
    static final double INFL_LOW = 50.0, INFL_HIGH = 75.0;
    static final double GENDER_DIFF = 10.0;
    static final int SMALL_N = 100;
    static final double SPEND_HIGH = 1.0, SPEND_LOW = 0.3;
    static final double DEV_MIN = 3.0;
    static final int DEV_TOP = 2;
    static final int USD_KRW = 1400; // 시험용 가정 환율
    static final double GENRE_ABS_LOW = 30.0;
    static final double GENRE_DIFF = 5.0;

    static final List<String> DEV_METRICS = List.of("intent.overall", "intent.unknownBrand", "intent.accessory",
            "intent.apparel", "intent.traditionalCulture", "hallyuInfluence", "reason.price", "reason.quality",
            "reason.brandTrend", "reason.mediaAppearance", "reason.wordOfMouth");

    static final Map<String, String> SCOPE = Map.ofEntries(
            Map.entry("R0", "country"), Map.entry("R3", "country"), Map.entry("R4", "country"), Map.entry("R6", "country"),
            Map.entry("R7", "country"), Map.entry("R9", "country"));

    /** 작품 장르 칩 → 조사 장르. 묶음 칩은 경험률이 높은 쪽 장르를 쓴다. */
    public static final Map<String, List<String>> GENRE_MAP = linked(
            "KPOP", List.of("music"), "DRAMA_FILM", List.of("drama", "film"),
            "WEBTOON_ANIMATION", List.of("webtoon", "animation"), "GAME", List.of("game"));

    static final Map<String, String> REASON_HINT = linked(
            "reason.price", "가격 대비 구성(세트, 실용 기능)을 강조",
            "reason.quality", "소재·마감·내구성을 상세 사진으로 보여주기",
            "reason.brandTrend", "작가와 작품 이야기, SNS 화제성을 앞세우기",
            "reason.usability", "실제 쓰임새를 보여주기",
            "reason.purchaseConvenience", "구매·배송이 쉽다는 점을 안내",
            "reason.wordOfMouth", "후기와 추천을 모으기",
            "reason.countryImage", "한국 작품이라는 점을 강조",
            "reason.mediaAppearance", "영상·웹툰으로 캐릭터를 먼저 노출");

    public static final Map<String, String> SEG_KO = linked("total", "전체", "male", "남성", "female", "여성",
            "age10s", "10대", "age20s", "20대", "age30s", "30대", "age40s", "40대", "age50s", "50대");

    record Rule(List<String> keys, String level, String hint) {}

    /** 좋아하는 이유 → 굿즈 방향. hint가 null이면 굿즈 조언에 쓰지 않는다(실존 인물 관련). */
    static final List<Rule> APPEAL_HINT = List.of(
            new Rule(List.of("배우", "스타가"), null, null),
            new Rule(List.of("연애"), null, "로맨스 장면과 감정을 담기"),
            new Rule(List.of("원작"), null, "작품 세계관과 이야기를 함께 소개"),
            new Rule(List.of("재미있는"), null, "놀이·게임 같은 재미 요소를 담기"),
            new Rule(List.of("스토리"), null, "장면·대사·이야기를 굿즈에 담기"),
            new Rule(List.of("퍼포먼스"), null, "무대·포즈·동작을 모티브로"),
            new Rule(List.of("음악"), null, "곡과 가사의 분위기를 디자인으로"),
            new Rule(List.of("인간적인"), null, "캐릭터·작가의 인간적인 이야기를 곁들이기"),
            new Rule(List.of("외모나 스타일"), null, "의상·스타일 감각을 디자인에 담기"),
            new Rule(List.of("생김새"), null, "캐릭터 생김새가 잘 보이게 크게 쓰기"),
            new Rule(List.of("캐릭터"), null, "캐릭터 성격이 드러나는 표정·포즈"),
            new Rule(List.of("제품 종류"), null, "옵션과 종류를 다양하게"),
            new Rule(List.of("영상미", "그래픽", "그림"), null, "그림체와 색감을 살리기"),
            new Rule(List.of("게임 플레이"), null, "게임 요소(아이템·도트)를 모티브로"),
            new Rule(List.of("한국 생활"), null, "한국 일상 요소를 곁들이기"),
            new Rule(List.of("소재 또는 장르"), null, "작품만의 독특한 소재를 앞세우기"),
            new Rule(List.of("컨셉", "포맷"), null, "콘셉트가 한눈에 보이게"),
            new Rule(List.of("사실적"), null, "사실적인 묘사를 살리기"),
            new Rule(List.of("디자인", "스타일"), null, "디자인과 스타일을 앞세우기"),
            new Rule(List.of("품질 대비 가격", "가격이 적당", "가격이 저렴"), null, "가격 대비 구성을 강조"),
            new Rule(List.of("품질"), null, "소재·마감을 상세 사진으로"),
            new Rule(List.of("가격"), null, "가격 대비 구성을 강조"));

    /** 꺼리는 이유 → (레벨, 굿즈 조언). 맞는 게 없으면 굿즈와 관계없어 건너뛴다. */
    static final List<Rule> BARRIER_HINT = List.of(
            new Rule(List.of("역사"), Hit.CAUTION, "역사·국가 상징 소재는 피하거나 조심하기"),
            new Rule(List.of("주위 반응"), Hit.INFO, "일상에서 부담 없이 쓸 수 있는 디자인 옵션도 함께"),
            new Rule(List.of("다양한 문화"), Hit.INFO, "현지 문화에 거슬리는 표현이 없는지 점검"),
            new Rule(List.of("한국어", "가사", "번역", "자막", "언어"), Hit.INFO, "한글 문구가 있으면 현지어를 같이 쓰고, 판매 문구는 현지어를 먼저"),
            new Rule(List.of("한국적 요소"), Hit.INFO, "한국 색은 디자인 포인트로만"),
            new Rule(List.of("진부", "획일"), Hit.INFO, "흔한 모티브 대신 작품 고유 요소를 앞세우기"),
            new Rule(List.of("상업적", "지나친 소비"), Hit.INFO, "랜덤 구성이나 여러 번 사게 만드는 구성은 피하기"),
            new Rule(List.of("자극적"), Hit.INFO, "자극적인 표현은 피하기"),
            new Rule(List.of("가격이 비싸"), Hit.INFO, "기본형·소형 옵션으로 가격 부담 줄이기"),
            new Rule(List.of("구매하기 어려"), Hit.INFO, "배송·결제 방법 안내를 앞에"),
            new Rule(List.of("품질이 떨어"), Hit.INFO, "소재·마감을 상세 사진으로"),
            new Rule(List.of("사이즈"), Hit.INFO, "사이즈 옵션 늘리기"));

    /** R10 손익분기. 가격 입력이 없으면 null. */
    public record Pricing(String level, Integer breakEven, String hint) {}

    public record Evaluation(LinkedHashMap<String, List<Hit>> byCountry, Pricing pricing) {}

    record Value(Number value, String label) {
        double v() { return value.doubleValue(); }
    }

    static Rule match(List<Rule> rules, String label) {
        for (Rule r : rules) {
            for (String k : r.keys()) {
                if (label.contains(k)) return r;
            }
        }
        return null;
    }

    static String appealHint(String label) {
        Rule r = match(APPEAL_HINT, label);
        return r == null ? null : r.hint();
    }

    /** 목적격 조사: 받침이 있으면 '을', 없으면 '를'. */
    static String obj(String word) {
        char last = word.charAt(word.length() - 1);
        boolean hasFinal = last >= '가' && last <= '힣' && (last - 0xAC00) % 28 != 0;
        return word + (hasFinal ? "을" : "를");
    }

    static Value segValue(JsonNode c, String metric, List<String> ages, String gender) {
        JsonNode vals = c.path("metrics").path(metric).path("values");
        JsonNode n = metric.startsWith("reason.") ? c.path("reasonSampleSize") : c.path("sampleSize");
        return weighted(vals, n, ages, gender);
    }

    static Value genreValue(JsonNode gc, String g, List<String> ages, String gender) {
        return weighted(gc.path("experience").path(g), gc.path("sampleSize"), ages, gender);
    }

    private static Value weighted(JsonNode vals, JsonNode n, List<String> ages, String gender) {
        if (ages != null && !ages.isEmpty()) {
            double sum = 0;
            long tot = 0;
            for (String a : ages) tot += n.path(a).longValue();
            for (String a : ages) sum += vals.path(a).doubleValue() * n.path(a).longValue();
            List<String> labels = ages.stream().map(SEG_KO::get).toList();
            return new Value(PyFormat.round(sum / tot, 1), String.join("·", labels));
        }
        if (gender != null) return new Value(PyFormat.number(vals.path(gender)), SEG_KO.get(gender));
        return new Value(PyFormat.number(vals.path("total")), "전체");
    }

    public static Evaluation evaluate(ReferenceData ref, Plan plan) {
        LinkedHashMap<String, List<Hit>> out = new LinkedHashMap<>();
        for (String code : plan.countries()) {
            JsonNode c = ref.segmentCountry(code);
            if (c.isMissingNode()) {
                out.put(code, List.of(new Hit(null, "R0", "자료 없음", "이 나라는 나라별 자료가 없어 점검하지 않음", null, null, null)));
                continue;
            }
            out.put(code, country(ref, plan, code, c));
        }
        return new Evaluation(out, pricing(plan));
    }

    private static List<Hit> country(ReferenceData ref, Plan plan, String code, JsonNode c) {
        List<String> ages = plan.targetAges();
        String gender = plan.targetGender(), cat = plan.goodsCategory();
        List<Hit> hits = new ArrayList<>();
        if (!ages.isEmpty()) { // 조사 대상(만 15~59세) 밖 나이대는 빼고, 남는 게 없으면 전체 열로 계산
            List<String> known = ages.stream().filter(a -> c.path("sampleSize").has(a) && a.startsWith("age")).toList();
            List<String> dropped = ages.stream().filter(a -> !known.contains(a)).toList();
            if (!dropped.isEmpty()) {
                hits.add(new Hit(code + "-R0-age", "R0", Hit.NOTE, String.join(", ", dropped) + "는 조사 대상(만 15~59세) 밖이라 "
                        + (known.isEmpty() ? "타깃 나이대 없이 전체 값으로 판단" : "나머지 나이대로만 판단"), null, null, null));
            }
            ages = known.isEmpty() ? null : known;
        } else {
            ages = null;
        }
        final List<String> a = ages;
        boolean accessoryOrApparel = "accessory".equals(cat) || "apparel".equals(cat);

        List<String> chips = plan.contentGenres();
        boolean genreOnly = chips.stream().anyMatch(GENRE_MAP::containsKey) && !chips.contains("ORIGINAL_CHARACTER");
        if (a != null && !genreOnly && (plan.surveyGenres()==null || chips.contains("ORIGINAL_CHARACTER"))) { // R1
            Value v = segValue(c, "characterExperience", a, null);
            Number t = total(c, "characterExperience");
            if (v.v() <= t.doubleValue() - CHAR_DIFF) {
                hits.add(hit(c, code, "R1", Hit.CAUTION, "타깃 나이대는 한국 캐릭터 경험이 적음 → 타깃 재검토, 또는 캐릭터보다 디자인·쓰임새로 소개", "characterExperience", v, Map.of("전체", t)));
            } else if (v.v() >= t.doubleValue() + CHAR_DIFF) {
                hits.add(hit(c, code, "R1", Hit.GOOD, "타깃 나이대가 한국 캐릭터를 많이 경험함 → 캐릭터를 전면에", "characterExperience", v, Map.of("전체", t)));
            }
        }
        if (accessoryOrApparel) { // R2
            String metric = "intent." + cat;
            Value v = segValue(c, metric, a, gender);
            if (v.v() < INTENT_LOW) hits.add(hit(c, code, "R2", Hit.CAUTION, "이 품목 구매 의향이 낮음 → 소량·예약 판매로 수요 먼저 확인", metric, v, null));
            else if (v.v() >= INTENT_HIGH) hits.add(hit(c, code, "R2", Hit.GOOD, "이 품목 구매 의향이 높음 → 구성·옵션을 늘려 볼 만함", metric, v, null));
        }
        { // R3: (값, 지표 이름) 내림차순 상위 2개
            List<Map.Entry<Value, String>> reasons = new ArrayList<>();
            for (String r : REASON_HINT.keySet()) reasons.add(Map.entry(segValue(c, r, a, gender), r));
            reasons.sort((x, y) -> {
                int byValue = Double.compare(y.getKey().v(), x.getKey().v());
                return byValue != 0 ? byValue : y.getValue().compareTo(x.getValue());
            });
            String lb = segValue(c, "reason.price", a, gender).label();
            for (int i = 0; i < 2; i++) {
                var e = reasons.get(i);
                hits.add(hit(c, code, "R3", Hit.INFO, "구매 이유 " + (i + 1) + "위 → " + REASON_HINT.get(e.getValue()), e.getValue(),
                        new Value(e.getKey().value(), lb), null));
            }
        }
        { // R4
            Value v = segValue(c, "intent.unknownBrand", a, gender);
            if (v.v() < UNKNOWN_LOW) hits.add(hit(c, code, "R4", Hit.CAUTION, "처음 보는 작가 제품은 잘 사지 않음 → 작가 소개·제작 과정·후기를 먼저", "intent.unknownBrand", v, null));
            else if (v.v() >= UNKNOWN_HIGH) hits.add(hit(c, code, "R4", Hit.GOOD, "처음 보는 작가 제품도 시도해 볼 여지가 큼", "intent.unknownBrand", v, null));
        }
        if (plan.motifTags().contains("traditional") || chips.contains("TRADITIONAL")) { // R5
            Value v = segValue(c, "intent.traditionalCulture", a, gender);
            if (v.v() < TRAD_LOW) hits.add(hit(c, code, "R5", Hit.CAUTION, "전통문화 관심이 낮음 → 전통 요소는 디자인 포인트로만", "intent.traditionalCulture", v, null));
            else if (v.v() >= TRAD_HIGH) hits.add(hit(c, code, "R5", Hit.GOOD, "전통문화 관심이 높음 → 한국 이야기·전통 요소를 앞세우기", "intent.traditionalCulture", v, null));
            else hits.add(hit(c, code, "R5", Hit.INFO, "전통문화 관심이 보통 → 전통 요소에 짧은 설명을 곁들이기", "intent.traditionalCulture", v, null));
        }
        { // R6
            Value v = segValue(c, "reason.mediaAppearance", a, gender);
            if (v.v() >= MEDIA_HIGH) hits.add(hit(c, code, "R6", Hit.INFO, "영상·방송 노출이 구매로 이어지는 편 → 짧은 영상·웹툰으로 캐릭터를 먼저 보여주기", "reason.mediaAppearance", v, null));
        }
        { // R7
            Value v = segValue(c, "hallyuInfluence", a, gender);
            if (v.v() < INFL_LOW) hits.add(hit(c, code, "R7", Hit.INFO, "한국 콘텐츠가 구매로 덜 이어짐 → 한국 굿즈라는 점보다 디자인·쓰임새를 앞세우기", "hallyuInfluence", v, null));
            else if (v.v() >= INFL_HIGH) hits.add(hit(c, code, "R7", Hit.GOOD, "한국 콘텐츠가 구매로 잘 이어짐 → 한국 작가 작품이라는 점을 전면에", "hallyuInfluence", v, null));
        }
        if (gender != null && accessoryOrApparel) { // R8
            String metric = "intent." + cat;
            JsonNode vals = c.path("metrics").path(metric).path("values");
            String other = "male".equals(gender) ? "female" : "male";
            Number mine = PyFormat.number(vals.path(gender)), theirs = PyFormat.number(vals.path(other));
            double d = PyFormat.round(mine.doubleValue() - theirs.doubleValue(), 1);
            Value v = new Value(mine, SEG_KO.get(gender));
            if (d >= GENDER_DIFF) hits.add(hit(c, code, "R8", Hit.GOOD, "타깃 성별의 구매 의향이 더 높음", metric, v, Map.of(SEG_KO.get(other), theirs)));
            else if (d <= -GENDER_DIFF) hits.add(hit(c, code, "R8", Hit.CAUTION, "반대 성별의 구매 의향이 더 높음 → 타깃 확장 검토", metric, v, Map.of(SEG_KO.get(other), theirs)));
        }
        if (accessoryOrApparel && plan.salePrice() != null) { // R12 가격 부담
            JsonNode ctx = c.path("context");
            double usd = PyFormat.round((double) plan.salePrice() / USD_KRW, 1);
            Number spend = PyFormat.number(ctx.path("monthlySpendUsd").path("fashion"));
            double ratio = PyFormat.round(usd / spend.doubleValue(), 2);
            Map<String, Number> compare = new LinkedHashMap<>();
            compare.put("판매가(USD, 가정 환율)", usd);
            compare.put("1인당 GDP(USD)", PyFormat.number(ctx.path("gdpPerCapitaUsd2024")));
            var ev = new Hit.Evidence("한국 패션 월평균 지출(패션 경험자)", "전체", spend, "USD/월", compare, ctx.path("pages").path("spend").asText());
            if (ratio >= SPEND_HIGH) {
                hits.add(new Hit(code + "-R12-fashionSpend", "R12", Hit.CAUTION, "한 개 가격이 이 나라 한국 패션 월평균 지출 이상 → 가격을 낮춘 기본형이나 소형 옵션을 함께 제안", ev, null, ratio));
            } else if (ratio <= SPEND_LOW) {
                hits.add(new Hit(code + "-R12-fashionSpend", "R12", Hit.GOOD, "월평균 지출에 비해 가격 부담이 작음 → 여러 개 묶음 구성도 가능", ev, null, ratio));
            }
        }
        if (a != null || gender != null) { // R13 타깃 집단이 그 나라 평균과 특히 다른 지표
            record Dev(double abs, String metric, Value v, Number t) {}
            List<Dev> devs = new ArrayList<>();
            for (String mtr : DEV_METRICS) {
                if(plan.surveyGenres()!=null && mtr.equals("intent.traditionalCulture") && !chips.contains("TRADITIONAL"))continue;
                if ((mtr.equals("intent.accessory") || mtr.equals("intent.apparel")) && !mtr.equals("intent." + cat)) continue;
                Value v = segValue(c, mtr, a, gender);
                Number t = total(c, mtr);
                double abs = Math.abs(v.v() - t.doubleValue());
                if (abs >= DEV_MIN) devs.add(new Dev(abs, mtr, v, t));
            }
            devs.sort((x, y) -> { // Python sorted(reverse=True) on (abs, metric, ...)
                int r = Double.compare(y.abs(), x.abs());
                return r != 0 ? r : y.metric().compareTo(x.metric());
            });
            for (Dev dv : devs.subList(0, Math.min(DEV_TOP, devs.size()))) {
                double d = PyFormat.round(dv.v().v() - dv.t().doubleValue(), 1);
                hits.add(hit(c, code, "R13", Hit.INFO, "타깃 집단은 이 지표가 나라 전체보다 " + (d > 0 ? "높음" : "낮음") + "("
                        + PyFormat.signed(d) + "%p) → 조언에 반영", dv.metric(), dv.v(), Map.of("전체", dv.t())));
            }
        }
        JsonNode gc = ref.genreCountry(code);
        if (gc != null && !gc.isMissingNode()) {
            Set<String> seen = new HashSet<>();
            for (String cg : chips) { // R14 장르 경험률, R15 좋아하는 이유, R16 꺼리는 이유
                List<String> sub = scopedGenres(plan, cg);
                if (sub == null || sub.isEmpty()) continue;
                String g = null;
                Value best = null;
                for (String s : sub) { // max((값, 장르))
                    Value v = genreValue(gc, s, a, gender);
                    if (best == null || v.v() > best.v() || (v.v() == best.v() && s.compareTo(g) > 0)) {
                        best = v;
                        g = s;
                    }
                }
                Value v = genreValue(gc, g, a, gender);
                double val = best.v();
                Number t = PyFormat.number(gc.path("experience").path(g).path("total"));
                String gko = ref.genreName(g);
                String label = "한국 " + gko + " 경험률";
                String page = gc.path("pages").path("experience").asText();
                String lb = v.label();
                if (val < GENRE_ABS_LOW) {
                    ghit(hits, seen, code, "R14", Hit.CAUTION, "이 나라 타깃은 한국 " + gko + " 경험이 적음 → 장르를 모르는 사람도 알아볼 디자인·설명, 또는 타깃·나라 재검토",
                            g, label, lb, best.value(), "전체".equals(lb) ? null : Map.of("전체", t), page);
                } else if (!"전체".equals(lb) && val <= t.doubleValue() - GENRE_DIFF) {
                    ghit(hits, seen, code, "R14", Hit.CAUTION, "타깃 집단은 한국 " + gko + " 경험이 나라 전체보다 적음 → 타깃 재검토, 또는 장르를 몰라도 통하는 디자인",
                            g, label, lb, best.value(), Map.of("전체", t), page);
                } else if (!"전체".equals(lb) && val >= t.doubleValue() + GENRE_DIFF) {
                    ghit(hits, seen, code, "R14", Hit.GOOD, "타깃 집단이 한국 " + obj(gko) + " 많이 경험함 → 장르 요소를 전면에",
                            g, label, lb, best.value(), Map.of("전체", t), page);
                }
                JsonNode f = gc.path("factors").path(g);
                if (f.isMissingNode()) continue;
                String fpage = gc.path("pages").path("factors").asText();
                String segLb = gko + " 경험자 전체";
                int used = 0, i = 0;
                for (JsonNode ap : f.path("appeal")) {
                    i++;
                    String adv = appealHint(ap.path("label").asText());
                    if (adv == null || used >= 2) continue;
                    used++;
                    ghit(hits, seen, code, "R15", Hit.INFO, obj(gko) + " 좋아하는 이유 '" + ap.path("label").asText() + "' "
                                    + PyFormat.repr(PyFormat.number(ap.path("top2"))) + "% → " + adv,
                            g + "-appeal" + i, "한국 " + gko + " 호감요인(1+2순위)", segLb, PyFormat.number(ap.path("top2")), null, fpage);
                }
                i = 0;
                for (JsonNode b : f.path("barrier")) {
                    i++;
                    String bl = b.path("label").asText();
                    Rule m = match(BARRIER_HINT, bl);
                    if (m == null || (bl.contains("사이즈") && !"apparel".equals(cat))) continue;
                    ghit(hits, seen, code, "R16", m.level(), obj(gko) + " 꺼리는 이유 '" + bl + "' "
                                    + PyFormat.repr(PyFormat.number(b.path("top2"))) + "% → " + m.hint(),
                            g + "-barrier" + i, "한국 " + gko + " 호감 저해요인(1+2순위)", segLb, PyFormat.number(b.path("top2")), null, fpage);
                }
            }
            JsonNode f = gc.path("factors").path("fashion");
            if ("apparel".equals(cat) && !f.isMissingNode()) { // R17 의류 품목: 패션 호감·저해요인
                String fpage = gc.path("pages").path("factors").asText();
                int i = 0, used = 0;
                for (JsonNode ap : f.path("appeal")) {
                    i++;
                    String adv = appealHint(ap.path("label").asText());
                    if (adv == null || used >= 1) continue;
                    used++;
                    ghit(hits, seen, code, "R17", Hit.INFO, "한국 패션을 좋아하는 이유 '" + ap.path("label").asText() + "' "
                                    + PyFormat.repr(PyFormat.number(ap.path("top2"))) + "% → " + adv,
                            "fashion-appeal" + i, "한국 패션 호감요인(1+2순위)", "패션 경험자 전체", PyFormat.number(ap.path("top2")), null, fpage);
                }
                i = 0;
                used = 0;
                for (JsonNode b : f.path("barrier")) {
                    i++;
                    Rule m = match(BARRIER_HINT, b.path("label").asText());
                    if (m == null || used >= 2) continue; // 꺼리는 이유는 앞의 2개까지
                    used++;
                    ghit(hits, seen, code, "R17", m.level(), "한국 패션을 꺼리는 이유 '" + b.path("label").asText() + "' "
                                    + PyFormat.repr(PyFormat.number(b.path("top2"))) + "% → " + m.hint(),
                            "fashion-barrier" + i, "한국 패션 호감 저해요인(1+2순위)", "패션 경험자 전체", PyFormat.number(b.path("top2")), null, fpage);
                }
            }
        }
        if (a != null && a.stream().anyMatch(x -> c.path("sampleSize").path(x).asLong() < SMALL_N)) { // R9
            List<String> small = a.stream().filter(x -> c.path("sampleSize").path(x).asLong() < SMALL_N).map(SEG_KO::get).toList();
            hits.add(new Hit(code + "-R9-sample", "R9", Hit.NOTE, String.join("·", small) + " 표본이 " + SMALL_N
                    + "명 미만이라 이 나라 수치는 참고용으로만 말하기", null, null, null));
        }
        return hits.stream().map(h -> h.withScope(SCOPE.getOrDefault(h.rule(), "plan"))).toList();
    }

    private static Pricing pricing(Plan plan) {
        if (!plan.hasPrices()) return null;
        int p = plan.salePrice(), u = plan.unitCost(), q = plan.minQuantity();
        if (p <= u) return new Pricing(Hit.CAUTION, null, "판매가가 원가보다 낮거나 같음");
        if (plan.moldCost() == null) return new Pricing(null, null, "판 제작비 없음");
        int be = (int) Math.ceil((double) plan.moldCost() / (p - u));
        return be <= q ? new Pricing(Hit.GOOD, be, "손익분기 " + be + "개 ≤ 최소 수량 " + q + "개 → 넉넉함")
                : new Pricing(Hit.CAUTION, be, "손익분기 " + be + "개 > 최소 수량 " + q + "개 → 판 제작비나 가격 조정");
    }

    private static Number total(JsonNode c, String metric) {
        return PyFormat.number(c.path("metrics").path(metric).path("values").path("total"));
    }

    private static Hit hit(JsonNode c, String code, String rule, String level, String hint, String metric, Value v,
                           Map<String, Number> compare) {
        JsonNode m = c.path("metrics").path(metric);
        return new Hit(code + "-" + rule + "-" + metric, rule, level, hint, new Hit.Evidence(m.path("label").asText(), v.label(),
                v.value(), m.path("unit").asText(), compare, m.path("page").asText()), null, null);
    }

    private static void ghit(List<Hit> hits, Set<String> seen, String code, String rule, String level, String hint, String key,
                             String metric, String segment, Number value, Map<String, Number> compare, String page) {
        String tail = hint.contains(" → ") ? hint.substring(hint.lastIndexOf(" → ") + 3) : hint;
        if (Set.of("R15", "R16", "R17").contains(rule) && seen.contains(tail)) return;
        seen.add(tail);
        hits.add(new Hit(code + "-" + rule + "-" + key, rule, level, hint,
                new Hit.Evidence(metric, segment, value, "%", compare, page), null, null));
    }

    /**
     * A18 result.markets 막대(서버 계산). 점검 항목이 걸리지 않은 값도 보여 주므로 규칙과 같은 계산 함수로 따로 구한다.
     * 장르 칩 순서대로 경험률 자료가 있는 장르(묶음 칩은 높은 쪽)와 오리지널 캐릭터를 최대 2개,
     * 없으면 TRADITIONAL은 전통문화 체험 의향, 그 밖은 캐릭터 경험률을 쓴다. Python 정답 구현에는 없는 Java 전용 계산이다.
     */
    public record Market(String country, String basis, String metricLabel, String segmentLabel, Number targetValue,
                         Number countryValue, String unit, String level, String evidenceId, String page) {}

    public static final int MARKETS_PER_COUNTRY = 2;

    public static List<Market> markets(ReferenceData ref, Plan plan) {
        List<Market> out = new ArrayList<>();
        for (String code : plan.countries()) {
            JsonNode c = ref.segmentCountry(code);
            if (c.isMissingNode()) continue;
            List<String> known = plan.targetAges().stream().filter(a -> c.path("sampleSize").has(a) && a.startsWith("age")).toList();
            List<String> ages = known.isEmpty() ? null : known;
            String gender = plan.targetGender();
            JsonNode gc = ref.genreCountry(code);
            List<Market> mine = new ArrayList<>();
            Set<String> used = new HashSet<>();
            for (String chip : plan.contentGenres()) {
                if (mine.size() >= MARKETS_PER_COUNTRY) break;
                List<String> sub = scopedGenres(plan, chip);
                if (sub != null && !sub.isEmpty() && gc != null && !gc.isMissingNode()) {
                    String g = null;
                    Value best = null;
                    for (String s : sub) {
                        Value v = genreValue(gc, s, ages, gender);
                        if (best == null || v.v() > best.v() || (v.v() == best.v() && s.compareTo(g) > 0)) {
                            best = v;
                            g = s;
                        }
                    }
                    if (!used.add("genre:" + g)) continue;
                    Number t = PyFormat.number(gc.path("experience").path(g).path("total"));
                    mine.add(market(code, chip, "한국 " + ref.genreName(g) + " 경험률", best, t, "%", code + "-R14-" + g,
                            gc.path("pages").path("experience").asText()));
                } else if ("ORIGINAL_CHARACTER".equals(chip) && used.add("characterExperience")) {
                    mine.add(metricMarket(c, code, chip, "characterExperience", "R1", ages, null));
                }
            }
            if (mine.isEmpty() && (plan.surveyGenres()==null || plan.contentGenres().contains("ORIGINAL_CHARACTER") || plan.contentGenres().contains("TRADITIONAL"))) {
                mine.add(plan.contentGenres().contains("TRADITIONAL")
                        ? metricMarket(c, code, "TRADITIONAL", "intent.traditionalCulture", "R5", ages, gender)
                        : metricMarket(c, code, plan.contentGenres().isEmpty() ? null : plan.contentGenres().get(0),
                        "characterExperience", "R1", ages, null));
            }
            out.addAll(mine);
        }
        return out;
    }

    private static Market metricMarket(JsonNode c, String code, String basis, String metric, String rule, List<String> ages, String gender) {
        JsonNode m = c.path("metrics").path(metric);
        return market(code, basis, m.path("label").asText(), segValue(c, metric, ages, gender), total(c, metric),
                m.path("unit").asText(), code + "-" + rule + "-" + metric, m.path("page").asText());
    }

    private static Market market(String code, String basis, String label, Value v, Number t, String unit, String id, String page) {
        double tv = v.v(), cv = t.doubleValue();
        String level = tv < GENRE_ABS_LOW || (!"전체".equals(v.label()) && tv <= cv - GENRE_DIFF) ? "CAUTION"
                : !"전체".equals(v.label()) && tv >= cv + GENRE_DIFF ? "GOOD" : null;
        return new Market(code, basis, label, v.label(), v.value(), t, unit, level, id, page);
    }

    @SuppressWarnings("unchecked")
    private static <V> Map<String, V> linked(Object... kv) {
        Map<String, V> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (V) kv[i + 1]);
        return Collections.unmodifiableMap(m);
    }
}
