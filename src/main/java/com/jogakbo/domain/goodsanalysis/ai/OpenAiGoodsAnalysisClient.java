package com.jogakbo.domain.goodsanalysis.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OpenAI Chat Completions + Structured Outputs(response_format json_schema, strict).
 * 요청 모양은 2026-11-26 OpenAI 공식 문서(Structured model outputs, Create chat completion)로 확인했다.
 * SDK는 추가하지 않고 기존 외부 연동과 같은 RestClient를 쓴다.
 */
@Slf4j
@Component
class OpenAiGoodsAnalysisClient implements GoodsAnalysisAi {
    private final ObjectMapper json;
    private final RestClient.Builder builder;
    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final Double temperature;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Map<Duration, RestClient> clients = new ConcurrentHashMap<>();

    OpenAiGoodsAnalysisClient(ObjectMapper json, RestClient.Builder builder,
                              @Value("${app.openai.api-key:}") String apiKey,
                              @Value("${app.openai.model:}") String model,
                              @Value("${app.openai.base-url:https://api.openai.com/v1}") String baseUrl,
                              @Value("${app.openai.temperature:}") String temperature) {
        this.json = json;
        this.builder = builder;
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.model = model == null ? "" : model.strip();
        this.baseUrl = baseUrl;
        this.temperature = temperature == null || temperature.isBlank() ? null : Double.valueOf(temperature.strip());
    }

    @Override
    public boolean configured() {
        return !apiKey.isEmpty() && !model.isEmpty();
    }

    @Override
    public String model() {
        return model.isEmpty() ? null : model;
    }

    @Override
    public Reply complete(Call call) {
        ObjectNode body = json.createObjectNode();
        body.put("model", model);
        var messages = body.putArray("messages");
        messages.addObject().put("role", "system").put("content", call.system());
        messages.addObject().put("role", "user").put("content", call.user());
        body.putObject("response_format").put("type", "json_schema").set("json_schema", call.schema());
        body.put("max_completion_tokens", call.maxOutputTokens());
        if (temperature != null) body.put("temperature", temperature);
        JsonNode res;
        try {
            byte[] payload = json.writeValueAsBytes(body); // 길이를 알려 chunked 전송을 피한다
            res = client(call.timeout()).post().uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .contentLength(payload.length)
                    .body(payload)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            log.warn("OpenAI 호출 실패. kind={}, status={}", call.kind(), e.getStatusCode().value());
            throw new Failure("OpenAI status " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            if (timedOut(e)) throw new Timeout("OpenAI timeout", e);
            log.warn("OpenAI 연결 실패. kind={}, error={}", call.kind(), e.getClass().getSimpleName());
            throw new Failure("OpenAI connection", e);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new Failure("OpenAI request serialization", e);
        }
        if (res == null) throw new Failure("OpenAI empty response", null);
        JsonNode choice = res.path("choices").path(0);
        JsonNode usage = res.path("usage");
        String usedModel = res.path("model").asText(model);
        Integer in = usage.has("prompt_tokens") ? usage.path("prompt_tokens").asInt() : null;
        Integer out = usage.has("completion_tokens") ? usage.path("completion_tokens").asInt() : null;
        JsonNode details = usage.path("prompt_tokens_details");
        Integer cached = details.has("cached_tokens") ? details.path("cached_tokens").asInt() : null;
        JsonNode message = choice.path("message");
        if (message.path("refusal").isTextual() && !message.path("refusal").asText().isEmpty()) {
            return new Reply(null, "모델이 답을 거절함", usedModel, in, out, cached);
        }
        if ("length".equals(choice.path("finish_reason").asText(""))) {
            return new Reply(null, "출력이 최대 길이에서 잘림", usedModel, in, out, cached);
        }
        try {
            JsonNode output = json.readTree(message.path("content").asText(""));
            if (output == null || !output.isObject()) return new Reply(null, "JSON 객체가 아닌 출력", usedModel, in, out, cached);
            return new Reply(output, null, usedModel, in, out, cached);
        } catch (Exception e) {
            return new Reply(null, "JSON으로 읽을 수 없는 출력", usedModel, in, out, cached);
        }
    }

    private RestClient client(Duration timeout) {
        return clients.computeIfAbsent(timeout, t -> {
            var factory = new JdkClientHttpRequestFactory(http);
            factory.setReadTimeout(t);
            return builder.clone().baseUrl(baseUrl).requestFactory(factory).build();
        });
    }

    private static boolean timedOut(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof HttpTimeoutException || t instanceof SocketTimeoutException) return true;
        }
        return false;
    }
}
