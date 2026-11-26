package com.jogakbo.domain.goodsanalysis.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.assertThat;

class OpenAiGoodsAnalysisModerationTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void postsUtf8AndHandlesFlaggedClearInvalidHttpFailureAndDisabled() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> response = new AtomicReference<>("{\"results\":[{\"flagged\":true,\"categories\":{\"violence\":true,\"hate\":false}}]}");
        AtomicReference<String> request = new AtomicReference<>();
        server.createContext("/v1/moderations", e -> {
            request.set(new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = response.get().getBytes(StandardCharsets.UTF_8);
            e.getResponseHeaders().set("Content-Type", "application/json");
            e.sendResponseHeaders(response.get().equals("error") ? 503 : 200, body.length);
            e.getResponseBody().write(body); e.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            var client = new OpenAiGoodsAnalysisModeration(json, RestClient.builder(), "test-only", base, true, "omni-moderation-latest", 1);
            assertThat(client.check("달토끼").categories()).containsExactly("violence");
            assertThat(client.check("달토끼").flagged()).isTrue();
            assertThat(json.readTree(request.get()).path("input").asText()).isEqualTo("달토끼");
            assertThat(json.readTree(request.get()).path("model").asText()).isEqualTo("omni-moderation-latest");
            response.set("{\"results\":[{\"flagged\":false,\"categories\":{}}]}");
            assertThat(client.check("정상").flagged()).isFalse();
            response.set("{}"); assertThat(client.check("정상").status()).isEqualTo("INVALID");
            response.set("error"); assertThat(client.check("정상").flagged()).isFalse();
            assertThat(client.check("정상").status()).isEqualTo("FAILED");
            request.set(null);
            assertThat(new OpenAiGoodsAnalysisModeration(json, RestClient.builder(), "test-only", base, false, "m", 1).check("정상").status()).isEqualTo("DISABLED");
            assertThat(request.get()).isNull();
        } finally { server.stop(0); }
    }

    @Test
    void timeoutFailsOpen() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/moderations", e -> { try { Thread.sleep(1500); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); } finally { e.close(); } });
        server.start();
        try {
            var client = new OpenAiGoodsAnalysisModeration(json, RestClient.builder(), "test-only", "http://127.0.0.1:" + server.getAddress().getPort(), true, "m", 1);
            assertThat(client.check("정상").status()).isEqualTo("FAILED");
        } finally { server.stop(0); }
    }
}
