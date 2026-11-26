package com.jogakbo.domain.goodsanalysis.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;

/** POST /moderations; status is enforced by the pipeline. Never log source text or provider bodies. */
@Component
class OpenAiGoodsAnalysisModeration implements GoodsAnalysisModeration {
    private final ObjectMapper json;
    private final RestClient client;
    private final String key;
    private final String model;
    private final boolean enabled;

    OpenAiGoodsAnalysisModeration(ObjectMapper json, RestClient.Builder builder,
                                 @Value("${app.openai.api-key:}") String key,
                                 @Value("${app.openai.base-url:https://api.openai.com/v1}") String base,
                                 @Value("${app.goods-analysis.moderation-enabled:true}") boolean enabled,
                                 @Value("${app.goods-analysis.moderation-model:omni-moderation-latest}") String model,
                                 @Value("${app.goods-analysis.moderation-timeout-seconds:5}") long seconds) {
        this.json = json; this.key = key == null ? "" : key.strip(); this.model = model; this.enabled = enabled;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(seconds)).build());
        factory.setReadTimeout(Duration.ofSeconds(seconds));
        this.client = builder.clone().baseUrl(base).requestFactory(factory).build();
    }

    public Verdict check(String input) {
        if (!enabled || key.isEmpty()) return new Verdict(false, List.of(), "DISABLED");
        try {
            byte[] body = json.writeValueAsBytes(Map.of("model", model, "input", input));
            JsonNode response = client.post().uri("/moderations").header("Authorization", "Bearer " + key)
                    .contentType(MediaType.APPLICATION_JSON).contentLength(body.length).body(body).retrieve().body(JsonNode.class);
            JsonNode result = response == null ? null : response.path("results").path(0);
            if (result == null || !result.path("flagged").isBoolean()) return new Verdict(false, List.of(), "INVALID");
            List<String> categories = new ArrayList<>();
            result.path("categories").properties().forEach(e -> { if (e.getValue().asBoolean(false)) categories.add(e.getKey()); });
            return new Verdict(result.path("flagged").asBoolean(), List.copyOf(categories), "OK");
        } catch (Exception e) {
            return new Verdict(false, List.of(), "FAILED");
        }
    }
}
