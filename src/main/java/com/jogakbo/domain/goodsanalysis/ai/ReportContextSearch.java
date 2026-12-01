package com.jogakbo.domain.goodsanalysis.ai;

import com.jogakbo.domain.goodsanalysis.engine.Plan;
import com.jogakbo.domain.goodsanalysis.engine.PromptBuilder;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.util.List;

/**
 * 보고서 줄글 문단 검색(나라·장르·굿즈). 설정을 켜면 OpenAI 임베딩과 MySQL 문단 메모리 검색을 사용한다.
 * 빈 목록이면 프롬프트에 report_context를 넣지 않는다. 문단은 GPT 맥락으로만 쓰고 숫자 근거로 쓰지 않는다.
 */
public interface ReportContextSearch {
    List<PromptBuilder.ReportParagraph> search(Plan plan);

    @Component
    @ConditionalOnProperty(name = "app.goods-analysis.reports.enabled", havingValue = "false", matchIfMissing = true)
    class Empty implements ReportContextSearch {
        @Override
        public List<PromptBuilder.ReportParagraph> search(Plan plan) {
            return List.of();
        }
    }
}
