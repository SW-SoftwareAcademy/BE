package com.jogakbo.domain.goodsanalysis.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** A18 failure.code. 문구는 K4a "비책을 받지 못했어요" 화면 보조 문구용이다. */
@Getter
@RequiredArgsConstructor
public enum AnalysisFailureCode {
    INPUT_REJECTED("굿즈 기획 내용을 입력해 주세요."),
    AI_TIMEOUT("분석 시간이 길어져 결과를 받지 못했어요. 잠시 뒤 다시 시도해 주세요."),
    AI_OUTPUT_INVALID("조언을 확인하는 중 문제가 생겨 결과를 저장하지 못했어요. 다시 시도해 주세요."),
    INTERNAL_ERROR("분석 중 문제가 생겼어요. 잠시 뒤 다시 시도해 주세요.");

    private final String message;
}
