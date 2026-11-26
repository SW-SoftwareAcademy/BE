package com.jogakbo.domain.goodsanalysis.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Java 엔진이 정답 구현(data-processor/reference, Python)과 같은 결과를 내는지 본다.
 * 기대값은 data-processor/reference/export_java_fixtures.py로 만든다.
 */
class EngineParityTest {
    static final ObjectMapper JSON = new ObjectMapper();
    static JsonNode expected;
    static ReferenceData ref;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = EngineParityTest.class.getResourceAsStream("/jogakbichaek/expectations.json")) {
            expected = JSON.readTree(in);
        }
        ref = ReferenceData.load(JSON);
    }

    static Plan plan(JsonNode p) {
        return new Plan(p.path("name").asText(), p.path("description").asText(), p.path("concept").isTextual() ? p.path("concept").asText() : null,
                p.path("goods").asText(), p.path("goodsCategory").asText(), strings(p.path("contentGenres")), strings(p.path("countries")),
                strings(p.path("targetAges")), p.path("targetGender").isTextual() ? p.path("targetGender").asText() : null,
                strings(p.path("motifTags")), p.path("salePrice").asInt(), p.path("unitCost").asInt(), p.path("moldCost").asInt(),
                p.path("minQuantity").asInt(), false);
    }

    static List<String> strings(JsonNode n) {
        List<String> out = new ArrayList<>();
        n.forEach(x -> out.add(x.asText()));
        return out;
    }

    @Test
    void checkRulesMatchPythonForAllTestPlans() {
        int compared = 0;
        for (JsonNode c : expected.path("cases")) {
            String id = c.path("plan").path("id").asText();
            var eval = CheckRules.evaluate(ref, plan(c.path("plan")));
            JsonNode exp = c.path("hits");
            assertThat(eval.byCountry().keySet()).as(id).containsExactlyElementsOf(iterable(exp.fieldNames()));
            for (var e : eval.byCountry().entrySet()) {
                JsonNode expHits = exp.path(e.getKey());
                assertThat(e.getValue()).as(id + " " + e.getKey() + " count").hasSize(expHits.size());
                for (int i = 0; i < expHits.size(); i++) {
                    assertHit(id + " " + e.getKey() + "[" + i + "]", e.getValue().get(i), expHits.get(i));
                    compared++;
                }
            }
            JsonNode r10 = c.path("r10");
            assertThat(eval.pricing().level()).as(id + " r10").isEqualTo(r10.path("level").asText());
            assertThat(eval.pricing().hint()).as(id + " r10").isEqualTo(r10.path("hint").asText());
            assertThat(eval.pricing().breakEven()).as(id + " r10").isEqualTo(r10.has("breakEven") ? r10.path("breakEven").asInt() : null);
        }
        assertThat(compared).isGreaterThan(400);
    }

    @Test
    void selectionAndMessagesMatchPython() {
        assertThat(ref.mainSystem()).isEqualTo(expected.path("systemMessage").asText());
        int cases = 0;
        for (JsonNode c : expected.path("cases")) {
            if (!c.has("highlights")) continue;
            String id = c.path("plan").path("id").asText();
            Plan p = plan(c.path("plan"));
            var built = PromptBuilder.build(ref, p, CheckRules.evaluate(ref, p), null, null);
            assertThat(built.highlights().stream().map(x -> x.hit().id()).toList()).as(id).containsExactlyElementsOf(strings(c.path("highlights")));
            Map<String, List<String>> countries = new LinkedHashMap<>();
            built.countries().forEach((k, v) -> countries.put(k, v.stream().map(Hit::id).toList()));
            Map<String, List<String>> expCountries = new LinkedHashMap<>();
            c.path("countries").properties().forEach(f -> expCountries.put(f.getKey(), strings(f.getValue())));
            assertThat(countries).as(id).isEqualTo(expCountries);
            assertThat(built.languages()).as(id).containsExactlyElementsOf(strings(c.path("languages")));
            assertThat(built.user()).as(id + " user message").isEqualTo(c.path("userMessage").asText());
            assertThat(PromptBuilder.precheck(ref, p).user()).as(id + " precheck").isEqualTo(c.path("precheckUserMessage").asText());
            cases++;
        }
        assertThat(cases).isEqualTo(26);
    }

    @Test
    void validatorFindsTheSameProblemsAsPython() throws Exception {
        for (JsonNode v : expected.path("validations")) {
            JsonNode planNode = null;
            for (JsonNode c : expected.path("cases")) if (c.path("plan").path("id").asText().equals(v.path("planId").asText())) planNode = c.path("plan");
            Plan p = plan(planNode);
            JsonNode out;
            try (InputStream in = getClass().getResourceAsStream("/jogakbichaek/fixtures/" + v.path("fixture").asText())) {
                out = JSON.readTree(in);
            }
            List<String> errors = "main".equals(v.path("kind").asText())
                    ? OutputValidator.validate(out, PromptBuilder.build(ref, p, CheckRules.evaluate(ref, p), null, null), ref)
                    : OutputValidator.validatePrecheck(out, p, PromptBuilder.precheck(ref, p).targetGiven());
            List<String> expPrefixes = strings(v.path("errors")).stream().map(EngineParityTest::prefix).toList();
            assertThat(errors.stream().map(EngineParityTest::prefix).toList()).as(v.path("fixture").asText()).containsExactlyElementsOf(expPrefixes);
        }
    }

    private static String prefix(String error) {
        int i = error.indexOf(": ");
        String head = i < 0 ? error : error.substring(0, i);
        String rest = i < 0 ? "" : error.substring(i + 2);
        // 목록 표기(Python ['a'] / Java [a])는 다르므로 앞부분 낱말만 비교한다
        int cut = rest.indexOf(' ', Math.min(rest.length(), 4));
        return (head + ": " + (cut < 0 ? rest : rest.substring(0, cut))).replace("'", "");
    }

    private static void assertHit(String where, Hit h, JsonNode e) {
        assertThat(h.id()).as(where + " id").isEqualTo(e.path("id").isTextual() ? e.path("id").asText() : null);
        assertThat(h.rule()).as(where + " rule").isEqualTo(e.path("rule").asText());
        assertThat(h.level()).as(where + " level").isEqualTo(e.path("level").asText());
        assertThat(h.hint()).as(where + " hint").isEqualTo(e.path("hint").asText());
        assertThat(h.scope()).as(where + " scope").isEqualTo(e.path("scope").isTextual() ? e.path("scope").asText() : null);
        if (e.has("ratio")) assertThat(h.ratio()).as(where + " ratio").isEqualTo(e.path("ratio").asDouble());
        JsonNode ev = e.path("evidence");
        if (ev.isMissingNode() || ev.isNull()) {
            assertThat(h.evidence()).as(where + " evidence").isNull();
            return;
        }
        Hit.Evidence x = h.evidence();
        assertThat(x.metric()).as(where + " metric").isEqualTo(ev.path("metric").asText());
        assertThat(x.segment()).as(where + " segment").isEqualTo(ev.path("segment").asText());
        assertThat(x.value().doubleValue()).as(where + " value").isEqualTo(ev.path("value").asDouble());
        assertThat(PyFormat.repr(x.value())).as(where + " value repr").isEqualTo(ev.path("value").isIntegralNumber()
                ? Long.toString(ev.path("value").asLong()) : Double.toString(ev.path("value").asDouble()));
        assertThat(x.unit()).as(where + " unit").isEqualTo(ev.path("unit").asText());
        assertThat(x.page()).as(where + " page").isEqualTo(ev.path("page").asText());
        JsonNode cmp = ev.path("compare");
        if (cmp.isNull() || cmp.isMissingNode()) {
            assertThat(x.compare()).as(where + " compare").isNull();
        } else {
            assertThat(x.compare().keySet()).as(where + " compare keys").containsExactlyElementsOf(iterable(cmp.fieldNames()));
            cmp.properties().forEach(f -> assertThat(x.compare().get(f.getKey()).doubleValue()).as(where + " compare " + f.getKey())
                    .isEqualTo(f.getValue().asDouble()));
        }
    }

    private static List<String> iterable(Iterator<String> it) {
        List<String> out = new ArrayList<>();
        it.forEachRemaining(out::add);
        return out;
    }
}
