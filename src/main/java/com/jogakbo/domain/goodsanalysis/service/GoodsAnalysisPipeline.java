package com.jogakbo.domain.goodsanalysis.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.goodsanalysis.ai.GoodsAnalysisAi;
import com.jogakbo.domain.goodsanalysis.ai.GoodsAnalysisModeration;
import com.jogakbo.domain.goodsanalysis.ai.ReportContextSearch;
import com.jogakbo.domain.goodsanalysis.dto.response.GoodsAnalysisResponse;
import com.jogakbo.domain.goodsanalysis.engine.*;
import com.jogakbo.domain.goodsanalysis.entity.AnalysisFailureCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.*;

/**
 * 분석 한 건의 처리 순서(jogakbichaek-prompt.md 1절): 사전 확인 → 점검 규칙 → 항목 고르기 → 보고서 문단 → 본 생성 → 검증 → 결과 조립.
 * DB를 건드리지 않는다. 저장은 {@link GoodsAnalysisRunner}가 한다.
 */
@Slf4j
@Component
class GoodsAnalysisPipeline {
    static final String RETRY_NOTE = "이전 출력의 문제:";
    static final Map<String, String> GOODS_KO = Map.of("KEYRING", "키링", "STICKER", "스티커", "POSTCARD", "엽서",
            "ACRYLIC_STAND", "아크릴 스탠드", "OTHER", "기타 굿즈");
    static final Set<String> ACCESSORY_GOODS = Set.of("KEYRING", "STICKER", "ACRYLIC_STAND");

    private final ReferenceData ref;
    private final GoodsAnalysisAi ai;
    private final GoodsAnalysisModeration moderation;
    private final ReportContextSearch reports;
    private final GoodsAnalysisResultAssembler assembler;
    private final Duration precheckTimeout;
    private final Duration mainTimeout;
    private final int precheckMaxTokens;
    private final int mainMaxTokens;

    GoodsAnalysisPipeline(ReferenceData ref, GoodsAnalysisAi ai, GoodsAnalysisModeration moderation,
                          ReportContextSearch reports, GoodsAnalysisResultAssembler assembler,
                          @Value("${app.goods-analysis.precheck-timeout-seconds:15}") long precheckTimeout,
                          @Value("${app.goods-analysis.main-timeout-seconds:60}") long mainTimeout,
                          @Value("${app.goods-analysis.precheck-max-tokens:1000}") int precheckMaxTokens,
                          @Value("${app.goods-analysis.main-max-tokens:6000}") int mainMaxTokens) {
        this.ref = ref;
        this.ai = ai;
        this.moderation = moderation;
        this.reports = reports;
        this.assembler = assembler;
        this.precheckTimeout = Duration.ofSeconds(precheckTimeout);
        this.mainTimeout = Duration.ofSeconds(mainTimeout);
        this.precheckMaxTokens = precheckMaxTokens;
        this.mainMaxTokens = mainMaxTokens;
    }

    record Outcome(Map<String, Object> result, AnalysisFailureCode failure, Map<String, Object> trace, String model) {
        boolean succeeded() { return failure == null; }
    }

    String dataVersion() { return ref.version(); }

    Outcome analyze(Long analysisId, GoodsAnalysisResponse.Input input) {
        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("promptVersion", PromptBuilder.PROMPT_VERSION);
        trace.put("dataVersion", ref.version());
        if (!ai.configured()) {
            trace.put("reason", "AI_NOT_CONFIGURED");
            log.warn("조각비책 분석 중단: OpenAI 키·모델이 설정되지 않음. analysisId={}", analysisId);
            return new Outcome(null, AnalysisFailureCode.INTERNAL_ERROR, trace, null);
        }
        String model = ai.model();
        long started = System.nanoTime();
        Plan plan = toPlan(input);

        var verdict = moderation.check(String.join("\n", plan.name(), plan.description(), plan.concept() == null ? "" : plan.concept()));
        trace.put("moderation", Map.of("status", verdict.status(), "categories", verdict.categories()));
        if (!Set.of("OK", "DISABLED").contains(verdict.status())) {
            return finish(analysisId,started,trace,model,null,AnalysisFailureCode.INTERNAL_ERROR);
        }
        if (verdict.flagged()) {
            trace.put("rejectionReason", "UNSAFE");
            return finish(analysisId, started, trace, model, null, AnalysisFailureCode.INPUT_REJECTED);
        }

        // 1. 필수 사전 확인. 실패하면 본 생성·근거 검색 전에 중단한다.
        var pre = PromptBuilder.precheck(ref, plan);
        String rightsNotice = null;
        boolean inferred = false;
        Map<String, Object> preTrace = new LinkedHashMap<>();
        try {
            var reply = ai.complete(new GoodsAnalysisAi.Call("precheck", pre.system(), pre.user(), ref.precheckSchema(),
                    precheckTimeout, precheckMaxTokens));
            usage(preTrace, reply);
            List<String> errors = reply.output() == null ? List.of(reply.problem())
                    : OutputValidator.validatePrecheck(reply.output(), plan, pre.targetGiven());
            if (errors.isEmpty()) {
                JsonNode screening = reply.output().path("screening");
                String relevance = screening.path("relevance").asText();
                String reason = "GOODS_PLAN".equals(relevance) ? "GOODS_PLAN"
                        : screening.path("injection").asBoolean() ? "INJECTION" : relevance;
                if (!"GOODS_PLAN".equals(reason)) {
                    preTrace.put("status", "REJECTED");
                    trace.put("precheck", preTrace);
                    trace.put("rejectionReason", reason);
                    return finish(analysisId, started, trace, model, null, AnalysisFailureCode.INPUT_REJECTED);
                }
                String scope=reply.output().path("scope").path("decision").asText();
                if (!"IN_SCOPE".equals(scope)) {
                    preTrace.put("status", "REJECTED"); trace.put("precheck",preTrace);
                    trace.put("rejectionReason", "OUT_OF_SCOPE".equals(scope)?"OUT_OF_SCOPE":"INSUFFICIENT_DETAILS");
                    return finish(analysisId,started,trace,model,null,AnalysisFailureCode.INPUT_REJECTED);
                }
                plan=ScopeGate.apply(reply.output(),plan);
                preTrace.put("scope",scope); preTrace.put("appliedContentGenres",plan.contentGenres());
                preTrace.put("surveyGenres",plan.surveyGenres());
                JsonNode r = reply.output().path("rights");
                if (r.path("flagged").asBoolean(false)) rightsNotice = r.path("notice").asText();
                JsonNode t = reply.output().path("inferredTarget");
                if (!pre.targetGiven() && t.isObject()) {
                    List<String> ages = new ArrayList<>();
                    t.path("ageGroups").forEach(a -> ages.add(engineAge(a.asText())));
                    String gender = t.path("gender").isTextual() ? t.path("gender").asText().toLowerCase(Locale.ROOT) : null;
                    plan = plan.withTarget(ages, gender, true);
                    inferred = true;
                }
                preTrace.put("status", "OK");
            } else {
                preTrace.put("status", "INVALID");
                preTrace.put("errors", errors);
            }
        } catch (GoodsAnalysisAi.Timeout e) {
            preTrace.put("status", "TIMEOUT");
        } catch (RuntimeException e) {
            preTrace.put("status", "FAILED");
            preTrace.put("error", e.getClass().getSimpleName());
        }
        trace.put("precheck", preTrace);
        if (!"OK".equals(preTrace.get("status"))) {
            return finish(analysisId,started,trace,model,null,
                    "TIMEOUT".equals(preTrace.get("status"))?AnalysisFailureCode.AI_TIMEOUT:
                    "INVALID".equals(preTrace.get("status"))?AnalysisFailureCode.AI_OUTPUT_INVALID:AnalysisFailureCode.INTERNAL_ERROR);
        }

        // 2~4. 점검 규칙, 항목 고르기, 보고서 문단
        var evaluation = CheckRules.evaluate(ref, plan);
        List<PromptBuilder.ReportParagraph> context;
        try {
            context = reports.search(plan);
        } catch (RuntimeException e) {
            log.warn("보고서 문단 검색 실패, 문단 없이 진행. analysisId={}", analysisId);
            context = List.of();
        }
        var built = PromptBuilder.build(ref, plan, evaluation, context, null);
        trace.put("reportParagraphs", context.size());
        List<Map<String, Object>> reportReferences = context.stream().filter(p -> p.id() != null).map(p -> {
            Map<String, Object> citation = new LinkedHashMap<>();
            citation.put("id", p.id()); citation.put("countryCode", p.country()); citation.put("page", p.page());
            citation.put("pdfPage", p.pdfPage()); citation.put("title", p.sourceTitle()); citation.put("url", p.sourceUrl());
            citation.put("corpusVersion", p.corpusVersion());
            citation.put("sourceSha256", p.sourceSha256());
            return citation;
        }).toList();
        trace.put("reportReferences", reportReferences);
        trace.put("passedItems", built.passed().values().stream().map(x -> PromptBuilder.itemView(x.country(), x.hit())).toList());

        // 5~6. 본 생성과 검증. 오류가 있으면 오류 목록을 붙여 한 번 다시 부른다.
        List<Map<String, Object>> attempts = new ArrayList<>();
        trace.put("attempts", attempts);
        JsonNode output = null;
        List<String> errors = List.of();
        for (int attempt = 1; attempt <= 2 && output == null; attempt++) {
            String user = attempt == 1 ? built.user() : built.user() + "\n\n" + RETRY_NOTE + "\n- " + String.join("\n- ", errors)
                    + "\n고쳐서 다시 답해요.";
            Map<String, Object> at = new LinkedHashMap<>();
            attempts.add(at);
            GoodsAnalysisAi.Reply reply;
            try {
                reply = ai.complete(new GoodsAnalysisAi.Call("main", built.system(), user, PromptBuilder.outputSchema(ref.mainSchema(),built), mainTimeout, mainMaxTokens));
            } catch (GoodsAnalysisAi.Timeout e) {
                at.put("status", "TIMEOUT");
                return finish(analysisId, started, trace, model, null, AnalysisFailureCode.AI_TIMEOUT);
            } catch (GoodsAnalysisAi.Failure e) {
                at.put("status", "FAILED");
                return finish(analysisId, started, trace, model, null, AnalysisFailureCode.INTERNAL_ERROR);
            }
            usage(at, reply);
            if (reply.model() != null) model = reply.model();
            errors = reply.output() == null ? List.of(reply.problem()) : OutputValidator.validate(reply.output(), built, ref);
            if (errors.isEmpty()) {
                output = reply.output();
                at.put("status", "OK");
            } else {
                at.put("status", "INVALID");
                at.put("errors", errors);
            }
        }
        if (output == null) return finish(analysisId, started, trace, model, null, AnalysisFailureCode.AI_OUTPUT_INVALID);

        // 7. 결과 조립
        var result = assembler.assemble(input, plan, inferred, rightsNotice, evaluation, built, output);
        result.put("reportReferences", reportReferences);
        result.put("appliedContentGenres",plan.contentGenres());
        return finish(analysisId, started, trace, model, result, null);
    }

    private Outcome finish(Long analysisId, long started, Map<String, Object> trace, String model, Map<String, Object> result,
                           AnalysisFailureCode failure) {
        long millis = (System.nanoTime() - started) / 1_000_000;
        trace.put("elapsedMillis", millis);
        log.info("조각비책 분석 {}. analysisId={}, model={}, elapsedMs={}, attempts={}", failure == null ? "완료" : "실패(" + failure + ")",
                analysisId, model, millis, ((List<?>) trace.getOrDefault("attempts", List.of())).size());
        return new Outcome(result, failure, trace, model);
    }

    private static void usage(Map<String, Object> at, GoodsAnalysisAi.Reply reply) {
        if (reply.inputTokens() != null) at.put("inputTokens", reply.inputTokens());
        if (reply.outputTokens() != null) at.put("outputTokens", reply.outputTokens());
        if (reply.cachedTokens() != null) at.put("cachedTokens", reply.cachedTokens());
    }

    /** API 입력 → 점검 규칙 입력(Python 시험 구현의 키 형식). */
    static Plan toPlan(GoodsAnalysisResponse.Input in) {
        List<String> ages = in.targetAgeGroups() == null ? List.of() : in.targetAgeGroups().stream().map(GoodsAnalysisPipeline::engineAge).toList();
        String gender = in.targetGender() == null ? null : in.targetGender().toLowerCase(Locale.ROOT);
        return new Plan(in.workTitle(), in.workDescription(), in.concept(), GOODS_KO.getOrDefault(in.goodsType(), "기타 굿즈"),
                ACCESSORY_GOODS.contains(in.goodsType()) ? "accessory" : "other", in.contentGenres(), in.targetCountryCodes(),
                ages, gender, List.of(), in.salePrice(), in.productionCost(), in.fixedCost(), in.minProductionQuantity(), false);
    }

    /** AGE_10S → age10s */
    static String engineAge(String apiAge) {
        return "age" + apiAge.substring(4).toLowerCase(Locale.ROOT);
    }

    /** age10s → AGE_10S */
    static String apiAge(String engineAge) {
        return "AGE_" + engineAge.substring(3).toUpperCase(Locale.ROOT);
    }
}
