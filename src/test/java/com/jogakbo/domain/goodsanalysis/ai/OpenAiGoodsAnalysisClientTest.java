package com.jogakbo.domain.goodsanalysis.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** OpenAI Chat Completions 요청 모양과 응답 해석. 로컬 HTTP 서버만 쓰며 실제 OpenAI는 부르지 않는다. */
class OpenAiGoodsAnalysisClientTest {
    static final ObjectMapper JSON = new ObjectMapper();
    HttpServer server;
    final AtomicReference<String> respond = new AtomicReference<>();
    final AtomicReference<Integer> status = new AtomicReference<>(200);
    final AtomicReference<Long> delayMillis = new AtomicReference<>(0L);
    final AtomicReference<JsonNode> lastBody = new AtomicReference<>();
    final AtomicReference<String> lastAuth = new AtomicReference<>();
    final AtomicReference<String> lastLength = new AtomicReference<>();
    OpenAiGoodsAnalysisClient client;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", ex -> {
            lastAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            lastLength.set(ex.getRequestHeaders().getFirst("Content-Length"));
            lastBody.set(JSON.readTree(ex.getRequestBody().readAllBytes()));
            try {
                Thread.sleep(delayMillis.get());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] out = respond.get().getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status.get(), out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        client = new OpenAiGoodsAnalysisClient(JSON, RestClient.builder(), "test-key-not-real", "test-model",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    GoodsAnalysisAi.Call call(Duration timeout) {
        return new GoodsAnalysisAi.Call("main", "system text", "user text",
                JSON.createObjectNode().put("name", "jogakbichaek_result").put("strict", true), timeout, 1500);
    }

    static String completion(String content, String finish, String refusal) throws Exception {
        var root = JSON.createObjectNode().put("model", "test-model-2026");
        var msg = root.putArray("choices").addObject().put("finish_reason", finish).putObject("message");
        msg.put("role", "assistant").put("content", content);
        if (refusal == null) msg.putNull("refusal"); else msg.put("refusal", refusal);
        root.putObject("usage").put("prompt_tokens", 900).put("completion_tokens", 120).putObject("prompt_tokens_details").put("cached_tokens", 512);
        return JSON.writeValueAsString(root);
    }

    @Test
    void sendsStructuredOutputRequestAndReadsReply() throws Exception {
        respond.set(completion("{\"planning\":\"좋아요\"}", "stop", null));
        var reply = client.complete(call(Duration.ofSeconds(5)));
        assertThat(reply.output().path("planning").asText()).isEqualTo("좋아요");
        assertThat(reply.problem()).isNull();
        assertThat(reply.model()).isEqualTo("test-model-2026");
        assertThat(reply.inputTokens()).isEqualTo(900);
        assertThat(reply.outputTokens()).isEqualTo(120);
        assertThat(reply.cachedTokens()).isEqualTo(512);

        JsonNode body = lastBody.get();
        assertThat(body.path("model").asText()).isEqualTo("test-model");
        assertThat(body.path("messages").get(0).path("role").asText()).isEqualTo("system");
        assertThat(body.path("messages").get(1).path("content").asText()).isEqualTo("user text");
        assertThat(body.path("response_format").path("type").asText()).isEqualTo("json_schema");
        assertThat(body.path("response_format").path("json_schema").path("strict").asBoolean()).isTrue();
        assertThat(body.path("max_completion_tokens").asInt()).isEqualTo(1500);
        assertThat(body.has("temperature")).isFalse();
        assertThat(lastAuth.get()).isEqualTo("Bearer test-key-not-real");
        assertThat(lastLength.get()).isNotNull();
        assertThat(client.configured()).isTrue();
    }

    @Test
    void refusalTruncationAndNonJsonBecomeProblems() throws Exception {
        respond.set(completion("", "stop", "할 수 없어요"));
        assertThat(client.complete(call(Duration.ofSeconds(5))).problem()).contains("거절");
        respond.set(completion("{\"planning\":", "length", null));
        assertThat(client.complete(call(Duration.ofSeconds(5))).problem()).contains("잘림");
        respond.set(completion("not json", "stop", null));
        var reply = client.complete(call(Duration.ofSeconds(5)));
        assertThat(reply.output()).isNull();
        assertThat(reply.problem()).isNotBlank();
    }

    @Test
    void serverErrorIsFailureAndSlowReplyIsTimeout() throws Exception {
        status.set(500);
        respond.set("{\"error\":{\"message\":\"boom\"}}");
        assertThatThrownBy(() -> client.complete(call(Duration.ofSeconds(5)))).isInstanceOf(GoodsAnalysisAi.Failure.class);
        status.set(200);
        respond.set(completion("{}", "stop", null));
        delayMillis.set(1500L);
        assertThatThrownBy(() -> client.complete(call(Duration.ofMillis(300)))).isInstanceOf(GoodsAnalysisAi.Timeout.class);
    }

    @Test
    void missingKeyOrModelIsNotConfigured() {
        assertThat(new OpenAiGoodsAnalysisClient(JSON, RestClient.builder(), "", "m", "http://x", "").configured()).isFalse();
        assertThat(new OpenAiGoodsAnalysisClient(JSON, RestClient.builder(), "k", " ", "http://x", "").configured()).isFalse();
        var withTemperature = new OpenAiGoodsAnalysisClient(JSON, RestClient.builder(), "k", "m",
                "http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "0.3");
        respond.set("{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"{}\"}}]}");
        withTemperature.complete(call(Duration.ofSeconds(5)));
        assertThat(lastBody.get().path("temperature").asDouble()).isEqualTo(0.3);
    }
}
