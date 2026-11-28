package com.jogakbo.domain.translation.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

@Schema(description = "선택 기계 번역. 기존 원문 필드가 기준이며 없는 칸은 원문을 표시합니다. 일부 칸만 완료돼도 DONE입니다.")
public record TranslationBlock(String language,
        @Schema(allowableValues = {"DONE", "PENDING", "NOT_NEEDED", "UNAVAILABLE"}) String status,
        boolean machineTranslated, @Schema(nullable = true, description = "혼합·미감지면 null") String sourceLanguage,
        @Schema(description = "원문 칸 이름별 번역문. 원문 필드의 값과 의미는 바뀌지 않습니다") Map<String,String> fields) {}
