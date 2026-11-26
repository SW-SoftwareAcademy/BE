package com.jogakbo.domain.goodsanalysis.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.goodsanalysis.dto.response.GoodsAnalysisResponse;
import com.jogakbo.domain.goodsanalysis.engine.*;
import com.jogakbo.domain.goodsanalysis.repository.GoodsAnalysisRepository;
import com.jogakbo.domain.project.entity.ProjectStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * GPT 문장에 서버 값을 붙여 A18 result를 만든다(jogakbichaek-prompt.md 4-1).
 * 문장은 검증을 통과한 GPT 출력, 막대·가격·근거·출처·문양 정보는 서버 계산값이다.
 */
@Component
@RequiredArgsConstructor
class GoodsAnalysisResultAssembler {
    static final String HALLYU = "HALLYU_SURVEY";
    static final String SYMBOL = "SYMBOL_DICTIONARY";
    static final String DESIGN = "DESIGN_PATTERN";
    static final int DESIGNS_MAX = 3;
    static final int SIMILAR_MAX = 3;
    static final List<ProjectStatus> SIMILAR_STATUSES = List.of(ProjectStatus.SHIPPED, ProjectStatus.FAILED);

    private final ReferenceData ref;
    private final GoodsAnalysisRepository analyses;

    Map<String, Object> assemble(GoodsAnalysisResponse.Input input, Plan plan, boolean inferred, String rightsNotice,
                                 CheckRules.Evaluation evaluation, PromptBuilder.Built built, JsonNode out) {
        Map<String, Object> r = new LinkedHashMap<>();
        Map<String, Object> target = new LinkedHashMap<>();
        target.put("ageGroups", plan.targetAges().stream().map(GoodsAnalysisPipeline::apiAge).toList());
        target.put("gender", plan.targetGender() == null ? null : plan.targetGender().toUpperCase(Locale.ROOT));
        target.put("inferred", inferred);
        r.put("appliedTarget", target);
        r.put("rightsNotice", rightsNotice == null ? null : Map.of("text", rightsNotice));

        LinkedHashSet<String> usedIds = new LinkedHashSet<>();
        List<Map<String, Object>> highlights = new ArrayList<>();
        Iterator<JsonNode> texts = out.path("highlights").iterator();
        for (var x : built.highlights()) {
            Map<String, Object> h = new LinkedHashMap<>();
            h.put("level", x.hit().levelEn());
            h.put("countryCode", x.country());
            h.put("text", texts.next().path("text").asText());
            List<String> ids = x.hit().evidence() == null ? List.of() : List.of(x.hit().id());
            h.put("evidenceIds", ids);
            usedIds.addAll(ids);
            highlights.add(h);
        }
        r.put("highlights", highlights);
        r.put("planning", out.path("planning").asText());

        List<CheckRules.Market> markets = CheckRules.markets(ref, plan);
        r.put("markets", markets.stream().map(GoodsAnalysisResultAssembler::market).toList());

        Map<String, JsonNode> advices = new LinkedHashMap<>();
        out.path("conceptAdvices").forEach(a -> advices.put(a.path("countryCode").asText(), a));
        List<Map<String, Object>> concept = new ArrayList<>();
        built.countries().keySet().forEach(code -> {
            JsonNode a = advices.get(code);
            if (a == null) return;
            List<String> ids = new ArrayList<>();
            a.path("usedIds").forEach(i -> {
                var passed = built.passed().get(i.asText());
                if (passed != null && passed.hit().evidence() != null && !ids.contains(i.asText())) ids.add(i.asText());
            });
            usedIds.addAll(ids);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("countryCode", code);
            m.put("text", a.path("text").asText());
            m.put("evidenceIds", ids);
            concept.add(m);
        });
        r.put("conceptAdvices", concept);

        Map<String, Object> motif = motif(out.path("culturalMotif"));
        r.put("culturalMotif", motif);
        r.put("pricing", pricing(input, evaluation.pricing()));

        Map<String, Object> intro = new LinkedHashMap<>();
        for (String lang : built.languages()) {
            JsonNode t = out.path("introTexts").path(lang);
            if (t.isTextual() && !t.asText().isEmpty()) intro.put(lang, t.asText());
        }
        r.put("introTexts", intro);
        r.put("similarProjects", similar(input.goodsType()));

        List<Map<String, Object>> evidence = new ArrayList<>();
        for (String id : usedIds) evidence.add(evidence(built.passed().get(id)));
        for (var m : markets) {
            if (usedIds.add(m.evidenceId())) {
                var passed = built.passed().get(m.evidenceId());
                evidence.add(passed != null && passed.hit().evidence() != null ? evidence(passed) : evidence(m));
            }
        }
        r.put("evidence", evidence);
        r.put("sources", sources(!evidence.isEmpty(), motif));
        r.put("isDemo", false);
        return r;
    }

    private static Map<String, Object> market(CheckRules.Market m) {
        Map<String, Object> x = new LinkedHashMap<>();
        x.put("countryCode", m.country());
        x.put("basis", m.basis());
        x.put("metricLabel", m.metricLabel());
        x.put("segmentLabel", m.segmentLabel());
        x.put("targetValue", m.targetValue());
        x.put("countryValue", m.countryValue());
        x.put("unit", m.unit());
        x.put("level", m.level());
        x.put("evidenceId", m.evidenceId());
        return x;
    }

    private Map<String, Object> evidence(PromptBuilder.CountryHit x) {
        Hit.Evidence e = x.hit().evidence();
        Map<String, Object> compare = null;
        if (e.compare() != null && !e.compare().isEmpty()) {
            var first = e.compare().entrySet().iterator().next();
            compare = new LinkedHashMap<>();
            compare.put("label", compareLabel(x.country(), first.getKey()));
            compare.put("value", first.getValue());
        }
        return evidence(x.hit().id(), x.country(), e.metric(), e.segment(), e.value(), compare, e.unit(), e.page());
    }

    private Map<String, Object> evidence(CheckRules.Market m) {
        Map<String, Object> compare = null;
        if (!"전체".equals(m.segmentLabel())) {
            compare = new LinkedHashMap<>();
            compare.put("label", compareLabel(m.country(), "전체"));
            compare.put("value", m.countryValue());
        }
        return evidence(m.evidenceId(), m.country(), m.metricLabel(), m.segmentLabel(), m.targetValue(), compare, m.unit(), m.page());
    }

    private static Map<String, Object> evidence(String id, String country, String label, String segment, Number value,
                                                Map<String, Object> compare, String unit, String page) {
        Map<String, Object> x = new LinkedHashMap<>();
        x.put("id", id);
        x.put("countryCode", country);
        x.put("label", label);
        x.put("segmentLabel", segment);
        x.put("value", value);
        x.put("compare", compare);
        x.put("unit", unit);
        x.put("sourceId", HALLYU);
        x.put("page", page);
        return x;
    }

    /** 점검 규칙의 비교값 이름 "전체"는 화면에서 "일본 전체"처럼 나라를 붙인다. */
    private static String compareLabel(String country, String key) {
        if (!"전체".equals(key)) return key;
        return switch (country) {
            case "JP" -> "일본 전체";
            case "US" -> "미국 전체";
            case "PH" -> "필리핀 전체";
            default -> country + " 전체";
        };
    }

    private Map<String, Object> motif(JsonNode m) {
        if (!m.isObject()) return null;
        JsonNode p = ref.pattern(m.path("patternId").asText());
        if (p == null) return null;
        List<Map<String, Object>> designs = new ArrayList<>();
        for (JsonNode d : p.path("designs")) {
            if (designs.size() >= DESIGNS_MAX) break;
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("did", d.path("did").asText());
            x.put("artifact", d.path("artifact").asText());
            x.put("url", d.path("url").asText());
            designs.add(x);
        }
        Map<String, Object> x = new LinkedHashMap<>();
        x.put("patternId", p.path("id").asText());
        x.put("category", p.path("category").asText());
        x.put("name", p.path("subcategory").asText());
        x.put("meaning", p.path("meaning").isTextual() ? p.path("meaning").asText() : null);
        x.put("suggestion", m.path("suggestion").asText());
        x.put("thumbnailUrl", null);
        x.put("designs", designs);
        x.put("sourceIds", designs.isEmpty() ? List.of(SYMBOL) : List.of(SYMBOL, DESIGN));
        return x;
    }

    /** 가격 묶음이 없으면 null. 판정은 점검 규칙 R10 계산을 그대로 쓴다(판 제작비가 없으면 손익분기·판정 null). */
    static Map<String, Object> pricing(GoodsAnalysisResponse.Input in, CheckRules.Pricing p) {
        if (p == null) return null;
        String verdict;
        if (in.salePrice() <= in.productionCost()) verdict = "LOSS";
        else if (p.breakEven() == null) verdict = null;
        else verdict = p.breakEven() <= in.minProductionQuantity() ? "ENOUGH" : "SHORT";
        Map<String, Object> x = new LinkedHashMap<>();
        x.put("productionCost", in.productionCost());
        x.put("salePrice", in.salePrice());
        x.put("fixedCost", in.fixedCost());
        x.put("minProductionQuantity", in.minProductionQuantity());
        x.put("breakEvenQuantity", p.breakEven());
        x.put("verdict", verdict);
        return x;
    }

    /** DEC-043: 같은 굿즈 종류의 결과가 나온 공동제작(SHIPPED·FAILED)을 최근 등록순으로 3개. 판매 예측 문구는 넣지 않는다. */
    private List<Map<String, Object>> similar(String goodsType) {
        if (goodsType == null) return List.of();
        return analyses.findSimilarProjects(goodsType, SIMILAR_STATUSES, PageRequest.of(0, SIMILAR_MAX)).stream().map(p -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("projectId", p.getId());
            x.put("status", p.getStatus().name());
            x.put("currentQuantity", p.getCurrentQuantity());
            x.put("goalQuantity", p.getGoalQuantity());
            x.put("title", p.getTitle());
            x.put("artistName", p.getArtist().getArtistName());
            x.put("unitPrice", p.getUnitPrice());
            return x;
        }).toList();
    }

    private List<Map<String, Object>> sources(boolean hallyu, Map<String, Object> motif) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (hallyu) {
            JsonNode s = ref.segmentSource();
            out.add(source(HALLYU, "2026 해외한류실태조사(2025년 기준)", s.path("org").asText(), year(s.path("title").asText()), "출처 표기",
                    s.path("url").asText()));
        }
        if (motif != null) {
            @SuppressWarnings("unchecked") List<String> ids = (List<String>) motif.get("sourceIds");
            JsonNode ps = ref.patternSources();
            if (ids.contains(SYMBOL)) out.add(patternSource(SYMBOL, ps.path("symbolDictionary")));
            if (ids.contains(DESIGN)) out.add(patternSource(DESIGN, ps.path("designPattern")));
        }
        return out;
    }

    private static Map<String, Object> patternSource(String id, JsonNode s) {
        String license = s.path("license").asText();
        int cut = license.indexOf('(');
        return source(id, s.path("title").asText(), s.path("org").asText(), year(s.path("version").asText()),
                cut < 0 ? license : license.substring(0, cut), s.path("url").asText());
    }

    private static Map<String, Object> source(String id, String title, String publisher, Integer year, String license, String url) {
        Map<String, Object> x = new LinkedHashMap<>();
        x.put("id", id);
        x.put("title", title);
        x.put("publisher", publisher);
        x.put("year", year);
        x.put("license", license);
        x.put("url", url);
        return x;
    }

    private static Integer year(String text) {
        var m = java.util.regex.Pattern.compile("(\\d{4})").matcher(text);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }
}
