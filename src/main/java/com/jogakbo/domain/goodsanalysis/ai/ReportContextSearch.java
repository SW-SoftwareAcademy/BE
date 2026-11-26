package com.jogakbo.domain.goodsanalysis.ai;

import com.jogakbo.domain.goodsanalysis.engine.Plan;
import com.jogakbo.domain.goodsanalysis.engine.PromptBuilder;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 보고서 줄글 문단 검색(나라·장르·굿즈). Qdrant·OpenAI 임베딩 연결은 범위 밖이라 기본 구현은 빈 목록이다.
 * 빈 목록이면 프롬프트에 report_context를 넣지 않는다. 문단은 GPT 맥락으로만 쓰고 숫자 근거로 쓰지 않는다.
 */
public interface ReportContextSearch {
    List<PromptBuilder.ReportParagraph> search(Plan plan);

    @Component
    class Empty implements ReportContextSearch {
        @Override
        public List<PromptBuilder.ReportParagraph> search(Plan plan) {
            return List.of();
        }
    }
}
