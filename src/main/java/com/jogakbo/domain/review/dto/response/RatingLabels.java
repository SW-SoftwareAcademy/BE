package com.jogakbo.domain.review.dto.response;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Map;

/** 평가는 저장된 한국어 문구 그대로 두고 응답에서만 바꾼다. 표에 없는 문구는 원문을 유지한다. */
final class RatingLabels {
    private record Label(String en, String ja) {}
    private static final Map<String, Label> LABELS = Map.of(
            "만족해요", new Label("Satisfied", "満足しています"),
            "보통이에요", new Label("Average", "普通です"),
            "아쉬워요", new Label("Disappointed", "残念でした"),
            "많이 늦었어요", new Label("Very late", "かなり遅れました"),
            "기대와 달라요", new Label("Not what I expected", "期待と違いました"),
            "잘 지켰어요", new Label("On schedule", "予定どおりでした"),
            "조금 늦었어요", new Label("A little late", "少し遅れました"),
            "친절했어요", new Label("Friendly", "親切でした"));

    private RatingLabels() {}

    /** 후기 본문 번역과 같이 fil 은 영어를 쓴다. */
    static void localize(ObjectNode node, String language, String... fields) {
        if ("ko".equals(language)) return;
        for (String field : fields) {
            Label label = LABELS.get(node.path(field).asText(""));
            if (label != null) node.put(field, "ja".equals(language) ? label.ja() : label.en());
        }
    }
}
