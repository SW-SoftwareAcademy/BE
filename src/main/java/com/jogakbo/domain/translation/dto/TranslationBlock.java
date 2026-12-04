package com.jogakbo.domain.translation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

@Schema(description = "선택 기계 번역. 기존 원문 필드가 기준이며 없는 칸은 원문을 표시합니다. 일부 칸만 완료돼도 DONE입니다.")
public record TranslationBlock(String language,
        @Schema(allowableValues = {"DONE", "PENDING", "NOT_NEEDED", "UNAVAILABLE"}) String status,
        boolean machineTranslated, @Schema(nullable = true, description = "혼합·미감지면 null") String sourceLanguage,
        @Schema(description = "원문 칸 이름별 번역문. 원문 필드의 값과 의미는 바뀌지 않습니다") Map<String,String> fields) {
    private static final List<String> STATUS_PRIORITY = List.of("DONE", "PENDING", "UNAVAILABLE", "NOT_NEEDED");

    /** 한 응답 칸에 번역 대상이 둘일 때(작가 문의 상세의 문의 본문과 공동제작 제목) 블록 하나로 합친다. */
    public TranslationBlock merge(TranslationBlock other) {
        var all = new TreeMap<>(fields);
        all.putAll(other.fields);
        // 번역할 것이 없는 대상은 원문 언어를 정할 때 넣지 않는다.
        String source = "NOT_NEEDED".equals(status) ? other.sourceLanguage
                : "NOT_NEEDED".equals(other.status) || Objects.equals(sourceLanguage, other.sourceLanguage) ? sourceLanguage : null;
        String strongest = STATUS_PRIORITY.indexOf(status) <= STATUS_PRIORITY.indexOf(other.status) ? status : other.status;
        return new TranslationBlock(language, strongest, machineTranslated || other.machineTranslated, source, all);
    }
}
