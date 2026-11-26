package com.jogakbo.domain.goodsanalysis.ai;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Duration;

/**
 * 조각비책 문장 생성 GPT 연결. 숫자와 근거는 서버가 정하고 GPT는 JSON 스키마에 맞춘 문장만 돌려준다.
 * 테스트는 가짜 구현을 쓴다. 키·프롬프트·작가 입력 원문은 로그에 남기지 않는다.
 */
public interface GoodsAnalysisAi {
    /** API 키와 모델이 모두 설정됐는지. 없으면 분석은 INTERNAL_ERROR로 끝난다(가짜 결과를 만들지 않음). */
    boolean configured();

    String model();

    Reply complete(Call call);

    /** @param schema OpenAI json_schema 형식(name, strict, schema) */
    record Call(String kind, String system, String user, JsonNode schema, Duration timeout, int maxOutputTokens) {}

    /** @param output 스키마에 맞춘 JSON. 거절·잘림·JSON 아님이면 null이고 problem에 이유가 있다(검증 실패처럼 다룬다) */
    record Reply(JsonNode output, String problem, String model, Integer inputTokens, Integer outputTokens, Integer cachedTokens) {}

    /** 제한 시간 초과. */
    class Timeout extends RuntimeException {
        public Timeout(String message, Throwable cause) { super(message, cause); }
    }

    /** 연결·인증·서버 오류처럼 다시 생성해도 나아지지 않는 실패. */
    class Failure extends RuntimeException {
        public Failure(String message, Throwable cause) { super(message, cause); }
    }
}
