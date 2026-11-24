package com.jogakbo.domain.support.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record FaqsResponse(
        @Schema(description = "표시 순서의 전체 질문 목록. 선택 언어에 등록된 질문이 없으면 빈 배열입니다.") List<Item> faqs
) {
    @Schema(name = "SupportFaq")
    public record Item(
            @Schema(description = "언어와 무관하게 같은 질문을 식별하는 ID", example = "1") Long faqId,
            @Schema(description = "선택 언어로 저장된 질문", example = "테스트 질문") String question,
            @Schema(description = "선택 언어로 저장된 답변. 앱이 펼치기·접기를 처리합니다.", example = "테스트 답변") String answer
    ) {}
}
