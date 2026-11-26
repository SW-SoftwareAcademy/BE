package com.jogakbo.domain.goodsanalysis.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.goodsanalysis.dto.response.GoodsAnalysisResponse;
import com.jogakbo.domain.goodsanalysis.engine.PromptBuilder;
import com.jogakbo.domain.goodsanalysis.entity.AnalysisFailureCode;
import com.jogakbo.domain.goodsanalysis.entity.GoodsAnalysis;
import com.jogakbo.domain.goodsanalysis.entity.GoodsAnalysisStatus;
import com.jogakbo.domain.goodsanalysis.repository.GoodsAnalysisRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A19 접수가 커밋된 뒤 전용 executor에서 분석을 돌리고 결과를 저장한다. GPT 호출 동안에는 트랜잭션을 잡지 않는다.
 * 저장할 때 상태가 아직 같은 실행(analysisStartedAt)의 ANALYZING인지 다시 확인해, 정리 작업이 먼저 FAILED로 바꾼 건은 덮어쓰지 않는다.
 */
@Slf4j
@Component
public class GoodsAnalysisRunner {
    public record Requested(Long analysisId, LocalDateTime startedAt) {}

    private final GoodsAnalysisRepository analyses;
    private final GoodsAnalysisPipeline pipeline;
    private final TaskExecutor executor;
    private final ObjectMapper json;
    private final TransactionTemplate transaction;
    private final Duration staleAfter;

    GoodsAnalysisRunner(GoodsAnalysisRepository analyses, GoodsAnalysisPipeline pipeline,
                        @Qualifier("goodsAnalysisExecutor") TaskExecutor executor, ObjectMapper json, PlatformTransactionManager manager,
                        @Value("${app.goods-analysis.stale-minutes:5}") long staleMinutes) {
        this.analyses = analyses;
        this.pipeline = pipeline;
        this.executor = executor;
        this.json = json;
        this.staleAfter = Duration.ofMinutes(staleMinutes);
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @TransactionalEventListener
    public void afterCommit(Requested event) {
        try {
            executor.execute(() -> run(event));
        } catch (TaskRejectedException e) {
            log.warn("조각비책 분석 작업을 접수하지 못했습니다. analysisId={}", event.analysisId());
            fail(event, AnalysisFailureCode.INTERNAL_ERROR, "EXECUTOR_REJECTED");
        }
    }

    void run(Requested event) {
        try {
            GoodsAnalysisResponse.Input input = transaction.execute(s -> analyses.findById(event.analysisId())
                    .filter(a -> sameRun(a, event))
                    .map(a -> json.convertValue(a.getInputSnapshot(), GoodsAnalysisResponse.Input.class))
                    .orElse(null));
            if (input == null) return;
            var outcome = pipeline.analyze(event.analysisId(), input);
            transaction.executeWithoutResult(s -> analyses.findLockedById(event.analysisId()).filter(a -> sameRun(a, event)).ifPresentOrElse(a -> {
                LocalDateTime now = LocalDateTime.now();
                if (outcome.succeeded()) {
                    a.complete(outcome.result(), outcome.trace(), outcome.model(), PromptBuilder.PROMPT_VERSION, pipeline.dataVersion(), now);
                } else {
                    a.fail(outcome.failure(), outcome.trace(), outcome.model(), PromptBuilder.PROMPT_VERSION, pipeline.dataVersion());
                }
            }, () -> log.info("조각비책 분석 결과를 버립니다(상태가 바뀜). analysisId={}", event.analysisId())));
        } catch (RuntimeException e) {
            log.error("조각비책 분석 중 오류. analysisId={}", event.analysisId(), e);
            fail(event, AnalysisFailureCode.INTERNAL_ERROR, e.getClass().getSimpleName());
        }
    }

    /** 앱 재시작 등으로 남은 오래된 ANALYZING을 FAILED(INTERNAL_ERROR)로 바꾼다. 바꾼 개수를 돌려준다. */
    public int failStale(LocalDateTime now) {
        LocalDateTime before = now.minus(staleAfter);
        int changed = 0;
        for (Long id : analyses.findStaleAnalyzing(before, PageRequest.of(0, 100))) {
            Boolean done = transaction.execute(s -> analyses.findLockedById(id)
                    .filter(a -> a.getStatus() == GoodsAnalysisStatus.ANALYZING && a.getAnalysisStartedAt().isBefore(before))
                    .map(a -> {
                        a.fail(AnalysisFailureCode.INTERNAL_ERROR, trace("STALE_ANALYZING"), a.getModelName(), PromptBuilder.PROMPT_VERSION,
                                pipeline.dataVersion());
                        return true;
                    }).orElse(false));
            if (Boolean.TRUE.equals(done)) {
                changed++;
                log.warn("오래된 조각비책 분석을 실패로 정리했습니다. analysisId={}", id);
            }
        }
        return changed;
    }

    private void fail(Requested event, AnalysisFailureCode code, String reason) {
        try {
            transaction.executeWithoutResult(s -> analyses.findLockedById(event.analysisId()).filter(a -> sameRun(a, event))
                    .ifPresent(a -> a.fail(code, trace(reason), null, PromptBuilder.PROMPT_VERSION, pipeline.dataVersion())));
        } catch (RuntimeException e) {
            log.error("조각비책 분석 실패 상태를 저장하지 못했습니다. analysisId={}", event.analysisId(), e);
        }
    }

    private static boolean sameRun(GoodsAnalysis a, Requested event) {
        return a.getStatus() == GoodsAnalysisStatus.ANALYZING && event.startedAt().equals(a.getAnalysisStartedAt());
    }

    private static Map<String, Object> trace(String reason) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("reason", reason);
        return t;
    }
}
