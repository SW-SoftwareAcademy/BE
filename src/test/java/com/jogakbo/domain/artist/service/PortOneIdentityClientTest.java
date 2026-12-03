package com.jogakbo.domain.artist.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.artist.exception.ArtistIdentityErrorCode;
import com.jogakbo.global.exception.CustomException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PortOneIdentityClientTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void looksUpOneVerificationWithTheApiSecretAndStore() throws Exception {
        var seen = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/identity-verifications/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            seen.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " "
                    + exchange.getRequestHeaders().getFirst("Authorization"));
            int status = path.endsWith("/ivmissing") ? 404 : path.endsWith("/ivbroken") ? 500 : 200;
            byte[] body = "{\"status\":\"READY\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var client = client(false, "http://127.0.0.1:" + server.getAddress().getPort());
            assertThat(client.lookup("ivfound").orElseThrow().path("status").asText()).isEqualTo("READY");
            assertThat(client.lookup("ivmissing")).isEmpty();
            assertThatThrownBy(() -> client.lookup("ivbroken")).isInstanceOfSatisfying(CustomException.class,
                    e -> assertThat(e.getErrorCode()).isEqualTo(ArtistIdentityErrorCode.UNAVAILABLE));
            assertThat(seen.getFirst()).isEqualTo("GET /identity-verifications/ivfound?storeId=store-fixture PortOne secret-fixture");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void acceptsATestChannelOnlyWhereItIsAllowed() {
        JsonNode live = json.valueToTree(Map.of("key", "channel-fixture", "type", "LIVE"));
        JsonNode test = json.valueToTree(Map.of("key", "channel-fixture", "type", "TEST"));
        JsonNode other = json.valueToTree(Map.of("key", "another", "type", "LIVE"));
        var strict = client(false, "http://127.0.0.1:1");
        var testing = client(true, "http://127.0.0.1:1");
        assertThat(strict.accepts(live)).isTrue();
        assertThat(strict.accepts(test)).isFalse();
        assertThat(testing.accepts(test)).isTrue();
        assertThat(testing.accepts(other)).isFalse();
    }

    private static PortOneIdentityClient client(boolean allowTest, String baseUrl) {
        return new PortOneIdentityClient("store-fixture", "channel-fixture", "secret-fixture", allowTest,
                RestClient.builder(), baseUrl);
    }
}
