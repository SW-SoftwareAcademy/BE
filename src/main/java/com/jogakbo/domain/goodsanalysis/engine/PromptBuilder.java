package com.jogakbo.domain.goodsanalysis.engine;

import java.util.*;

/**
 * GPT에 넘길 항목 고르기와 메시지 조립. data-processor/reference/build_prompt.py를 그대로 옮겼다.
 */
public final class PromptBuilder {
    private PromptBuilder() {}

    /** Enforce the current request's country-specific evidence ids in the provider schema too. */
    public static com.fasterxml.jackson.databind.JsonNode outputSchema(com.fasterxml.jackson.databind.JsonNode base, Built built) {
        var schema=(com.fasterxml.jackson.databind.node.ObjectNode)base.deepCopy();
        var properties=schema.path("schema").path("properties");
        var advice=(com.fasterxml.jackson.databind.node.ObjectNode)properties.path("conceptAdvices");
        var template=advice.path("items").deepCopy();
        var variants=advice.putObject("items").putArray("anyOf");
        built.countries().forEach((country,hits)->{
            var variant=(com.fasterxml.jackson.databind.node.ObjectNode)template.deepCopy();
            ((com.fasterxml.jackson.databind.node.ObjectNode)variant.path("properties").path("countryCode")).putArray("enum").add(country);
            var ids=(com.fasterxml.jackson.databind.node.ObjectNode)variant.path("properties").path("usedIds");
            if(hits.isEmpty())ids.put("maxItems",0);
            else {var allowed=((com.fasterxml.jackson.databind.node.ObjectNode)ids.path("items")).putArray("enum");hits.forEach(h->allowed.add(h.id()));}
            variants.add(variant);
        });
        if(!built.highlights().isEmpty()) {
            var ids=((com.fasterxml.jackson.databind.node.ObjectNode)properties.path("highlights").path("items").path("properties").path("itemId")).putArray("enum");
            built.highlights().forEach(h->ids.add(h.hit().id()));
        }
        return schema;
    }

    public static final String PROMPT_VERSION = "jb-2026-11-26-h6-scope";
    static final Map<String, String> COUNTRY_KO = linked("JP", "일본", "US", "미국", "PH", "필리핀");
    public static final Map<String, String> LANG_OF = linked("JP", "ja", "US", "en", "PH", "en");
    public static final Map<String, String> GENRE_KO = linked("ORIGINAL_CHARACTER", "오리지널 캐릭터", "KPOP", "K-pop",
            "DRAMA_FILM", "드라마·영화", "WEBTOON_ANIMATION", "웹툰·애니", "GAME", "게임", "TRADITIONAL", "전통문화",
            "K_LIFESTYLE", "한국 일상·음식", "OTHER", "기타");
    static final Map<String, String> CATEGORY_KO = linked("accessory", "한국산 액세서리", "apparel", "한국산 의류");
    static final Map<String, String> AGE_KO = linked("age10s", "10대", "age20s", "20대", "age30s", "30대", "age40s", "40대",
            "age50s", "50대", "age60s", "60대");
    static final Map<String, Integer> LEVEL_RANK = Map.of(Hit.CAUTION, 0, Hit.GOOD, 1, Hit.INFO, 2, Hit.NOTE, 3);
    static final List<String> RULE_RANK = List.of("R14", "R1", "R2", "R12", "R16", "R5", "R8", "R17", "R13", "R4", "R7", "R6", "R15", "R3");
    static final int HIGHLIGHTS = 3;
    static final int HIGHLIGHT_PER_COUNTRY = 2;
    static final int COUNTRY_ITEMS = 6;

    public record CountryHit(String country, Hit hit) {}

    public record Selection(List<CountryHit> highlights, LinkedHashMap<String, List<Hit>> countries) {}

    public record ReportParagraph(String country, String page, String text, String id, String sourceTitle,
                                  String sourceUrl, Integer pdfPage, String corpusVersion, String sourceSha256) {
        public ReportParagraph(String country, String page, String text) {
            this(country,page,text,null,null,null,null,null,null);
        }
    }

    /** 조립 결과. passed는 GPT에 넘긴 근거 id → (나라, 항목). */
    public record Built(String system, String user, List<CountryHit> highlights, LinkedHashMap<String, List<Hit>> countries,
                        Map<String, CountryHit> passed, List<String> languages, Plan plan) {}

    public record Precheck(String system, String user, boolean targetGiven) {}

    static int ruleRank(String r) {
        int i = RULE_RANK.indexOf(r);
        return i < 0 ? RULE_RANK.size() : i;
    }

    static int levelRank(String level) {
        return LEVEL_RANK.getOrDefault(level, 9);
    }

    public static Map<String, Object> itemView(String code, Hit h) {
        Hit.Evidence e = h.evidence();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", h.id());
        m.put("country", code);
        m.put("level", h.levelEn());
        m.put("hint", h.hint());
        m.put("metric", e == null ? null : e.metric());
        m.put("segment", e == null ? null : e.segment());
        m.put("value", e == null ? null : e.value());
        m.put("unit", e == null ? null : e.unit());
        m.put("compare", e == null ? null : e.compare());
        return m;
    }

    static int countryPrio(Hit h, int nth) {
        String r = h.rule(), lv = h.level();
        boolean planScope = h.planScope();
        if (Hit.CAUTION.equals(lv)) return 0;
        if ("R14".equals(r)) return 1;
        if (Set.of("R15", "R16", "R17").contains(r)) return nth == 0 ? 2 : 4;
        if (planScope && Hit.GOOD.equals(lv)) return 3;
        if (("R13".equals(r) || "R3".equals(r)) && nth == 0) return 5;
        if (!planScope) return 6;
        return 7;
    }

    private static Comparator<CountryHit> highlightOrder(Map<String, Integer> order) {
        return Comparator.<CountryHit>comparingInt(x -> x.hit().planScope() ? 0 : 1)
                .thenComparingInt(x -> levelRank(x.hit().level()))
                .thenComparingInt(x -> ruleRank(x.hit().rule()))
                .thenComparingInt(x -> order.getOrDefault(x.country(), 9));
    }

    /** 핵심 3가지와 나라별 항목. 같은 입력이면 늘 같은 결과. res는 대상 나라만 들어 있어야 한다. */
    public static Selection select(Plan plan, LinkedHashMap<String, List<Hit>> res) {
        Map<String, Integer> order = new HashMap<>();
        for (int i = 0; i < plan.countries().size(); i++) order.putIfAbsent(plan.countries().get(i), i);
        Comparator<CountryHit> key = highlightOrder(order);
        List<CountryHit> pool = new ArrayList<>();
        res.forEach((code, hits) -> hits.stream()
                .filter(h -> h.id() != null && !"R0".equals(h.rule()) && (Hit.CAUTION.equals(h.level()) || Hit.GOOD.equals(h.level())))
                .forEach(h -> pool.add(new CountryHit(code, h))));
        pool.sort(key);
        List<CountryHit> highlights = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        List<String> codes = new ArrayList<>(res.keySet());
        codes.sort((x, y) -> compareFirst(pool, key, x, y)); // 나라마다 가장 앞선 항목의 순서(stable)
        for (String code : codes) {
            CountryHit best = pool.stream().filter(x -> x.country().equals(code)).findFirst().orElse(null);
            if (best != null && highlights.size() < HIGHLIGHTS) {
                highlights.add(best);
                seen.add(best.hit().hint());
            }
        }
        for (CountryHit x : pool) { // 남은 자리
            if (highlights.size() >= HIGHLIGHTS) break;
            int limit = res.size() == 1 ? HIGHLIGHTS : HIGHLIGHT_PER_COUNTRY;
            long same = highlights.stream().filter(c -> c.country().equals(x.country())).count();
            if (highlights.contains(x) || seen.contains(x.hit().hint()) || same >= limit) continue;
            highlights.add(x);
            seen.add(x.hit().hint());
        }
        highlights.sort(key);

        LinkedHashMap<String, List<Hit>> countries = new LinkedHashMap<>();
        res.forEach((code, hits) -> {
            List<Hit> usable = hits.stream().filter(h -> h.id() != null && !"R0".equals(h.rule())).toList();
            List<Hit> notes = usable.stream().filter(h -> Hit.NOTE.equals(h.level())).toList();
            record Ranked(int prio, int rank, int idx, Hit hit) {}
            Map<String, Integer> nth = new HashMap<>();
            List<Ranked> ranked = new ArrayList<>();
            for (Hit h : usable) {
                if (Hit.NOTE.equals(h.level())) continue;
                ranked.add(new Ranked(countryPrio(h, nth.getOrDefault(h.rule(), 0)), ruleRank(h.rule()), ranked.size(), h));
                nth.merge(h.rule(), 1, Integer::sum);
            }
            ranked.sort(Comparator.comparingInt(Ranked::prio).thenComparingInt(Ranked::rank).thenComparingInt(Ranked::idx));
            List<Hit> picked = new ArrayList<>();
            int countryScope = 0;
            for (Ranked r : ranked) {
                Hit h = r.hit();
                if (!Hit.CAUTION.equals(h.level())) {
                    if (picked.size() >= COUNTRY_ITEMS) continue;
                    if ("country".equals(h.scope())) {
                        if (countryScope >= 1) continue;
                        countryScope++;
                    }
                }
                picked.add(h);
            }
            List<Hit> all = new ArrayList<>(picked);
            all.addAll(notes);
            countries.put(code, all);
        });
        return new Selection(highlights, countries);
    }

    private static int compareFirst(List<CountryHit> pool, Comparator<CountryHit> key, String a, String b) {
        CountryHit x = pool.stream().filter(p -> p.country().equals(a)).findFirst().orElse(null);
        CountryHit y = pool.stream().filter(p -> p.country().equals(b)).findFirst().orElse(null);
        if (x == null && y == null) return 0;
        if (x == null) return 1;
        if (y == null) return -1;
        return key.compare(x, y);
    }

    public static String planBlock(Plan plan, String inferredLabel) {
        String gender = "female".equals(plan.targetGender()) ? "여성" : "male".equals(plan.targetGender()) ? "남성" : "";
        String target = String.join("·", plan.targetAges().stream().map(AGE_KO::get).toList()) + (gender.isEmpty() ? "" : " " + gender);
        String suffix = plan.targetInferred() ? " (작품 설명에서 추정)" : " (작가 입력)";
        target = !target.strip().isEmpty() ? target.strip() + suffix
                : inferredLabel != null ? inferredLabel + " (작품 설명에서 추정)" : "정하지 않음";
        String price;
        if (!plan.hasPrices()) {
            price = "가격: 입력 없음";
        } else {
            int p = plan.salePrice(), u = plan.unitCost(), q = plan.minQuantity();
            Integer mold = plan.moldCost();
            boolean hasMold = mold != null && mold != 0;
            String be;
            if (p <= u) be = "판매가가 원가보다 낮거나 같음";
            else if (hasMold) {
                int n = (int) Math.ceil((double) mold / (p - u));
                be = "손익분기 " + n + "개(" + (n <= q ? "최소 수량 안" : "최소 수량 초과") + ")";
            } else be = "판 제작비 없음, 손익분기 계산 안 함";
            price = hasMold
                    ? "가격: 판매가 " + comma(p) + "원, 원가 " + comma(u) + "원, 판 제작비 " + comma(mold) + "원, 최소 수량 " + q + "개 → " + be
                    : "가격: 판매가 " + comma(p) + "원, 원가 " + comma(u) + "원, 최소 수량 " + q + "개 → " + be;
        }
        String genres = String.join(", ", plan.contentGenres().stream().map(GENRE_KO::get).toList());
        return String.join("\n", List.of(
                "작품명: " + InputGuard.escape(plan.name()),
                "작품 설명: " + InputGuard.escape(plan.description()),
                "굿즈: " + InputGuard.escape(plan.goods()) + " (조사 품목: " + CATEGORY_KO.getOrDefault(plan.goodsCategory(), "연결된 조사 품목 없음") + ")",
                "작품 장르: " + (genres.isEmpty() ? "없음" : genres),
                "콘셉트: " + InputGuard.escape(plan.concept() == null || plan.concept().isEmpty() ? plan.description() : plan.concept()),
                "판매 희망 나라: " + String.join(", ", plan.countries().stream().map(c -> COUNTRY_KO.getOrDefault(c, c)).toList()),
                "타깃: " + target,
                price));
    }

    public static Built build(ReferenceData ref, Plan plan, CheckRules.Evaluation evaluation,
                              List<ReportParagraph> reportContext, String inferredLabel) {
        LinkedHashMap<String, List<Hit>> res = new LinkedHashMap<>();
        evaluation.byCountry().forEach((c, h) -> { if (COUNTRY_KO.containsKey(c)) res.put(c, h); });
        Selection sel = select(plan, res);
        List<String> langs = new ArrayList<>(new TreeSet<>(res.keySet().stream().map(LANG_OF::get).toList()));
        List<String> blocks = new ArrayList<>();
        blocks.add("<plan>\n" + planBlock(plan, inferredLabel) + "\n</plan>");
        blocks.add("<highlight_items>\n" + String.join("\n", sel.highlights().stream()
                .map(x -> PyFormat.dumps(itemView(x.country(), x.hit()))).toList()) + "\n</highlight_items>");
        sel.countries().forEach((code, items) -> blocks.add("<checks country=\"" + code + "\">\n"
                + String.join("\n", items.stream().map(h -> PyFormat.dumps(itemView(code, h))).toList()) + "\n</checks>"));
        if (reportContext != null && !reportContext.isEmpty()) {
            blocks.add("<report_context>\n" + String.join("\n", reportContext.stream()
                    .map(r -> "[" + InputGuard.escape(r.country()) + " " + InputGuard.escape(r.page()) + "] " + InputGuard.escape(r.text())).toList()) + "\n</report_context>");
        }
        blocks.add("<output_languages>" + String.join(", ", langs) + "</output_languages>");
        Map<String, CountryHit> passed = new LinkedHashMap<>();
        sel.countries().forEach((c, items) -> items.forEach(h -> passed.put(h.id(), new CountryHit(c, h))));
        sel.highlights().forEach(x -> passed.put(x.hit().id(), x));
        return new Built(ref.mainSystem(), String.join("\n\n", blocks), sel.highlights(), sel.countries(), passed, langs, plan);
    }

    public static Precheck precheck(ReferenceData ref, Plan plan) {
        boolean given = !plan.targetAges().isEmpty() || plan.targetGender() != null;
        String genres = String.join(", ", plan.contentGenres().stream().map(GENRE_KO::get).toList());
        String user = String.join("\n", List.of(
                "<work>",
                "작품명: " + InputGuard.escape(plan.name()),
                "작품 설명: " + InputGuard.escape(plan.description()),
                "콘셉트: " + InputGuard.escape(plan.concept() == null ? "" : plan.concept()),
                "굿즈: " + InputGuard.escape(plan.goods()),
                "작품 장르: " + (genres.isEmpty() ? "없음" : genres),
                "</work>",
                "<target_given>" + (given ? "true" : "false") + "</target_given>"));
        return new Precheck(ref.precheckSystem(), user, given);
    }

    private static String comma(int v) {
        return String.format(Locale.US, "%,d", v);
    }

    private static Map<String, String> linked(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return Collections.unmodifiableMap(m);
    }
}
