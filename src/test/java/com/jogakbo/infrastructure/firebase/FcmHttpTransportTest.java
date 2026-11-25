package com.jogakbo.infrastructure.firebase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.jogakbo.domain.notification.service.PushSender;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import java.net.*;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;

/** Real loopback HTTP transport to a controlled FCM stand-in; no Google credentials or real devices. */
class FcmHttpTransportTest {
    private HttpServer server;
    private ExecutorService workers;
    private FcmHttpSender sender;
    private final ObjectMapper json = new ObjectMapper();
    private final AtomicReference<JsonNode> requestBody = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private int status = 200;
    private String response = "{\"name\":\"projects/test-project/messages/123\"}";
    private long delay;

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        workers = Executors.newVirtualThreadPerTaskExecutor(); server.setExecutor(workers);
        server.createContext("/", exchange -> {
            try (exchange) {
                requestBody.set(json.readTree(exchange.getRequestBody()));
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                path.set(exchange.getRequestURI().getPath());
                if (delay > 0) { try { Thread.sleep(delay); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; } }
                byte[] body = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, body.length); exchange.getResponseBody().write(body);
            }
        });
        server.start();
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofMillis(500));
        var rest = RestClient.builder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).requestFactory(factory).build();
        // Test-only access token bypasses any external OAuth call.
        var credentials = GoogleCredentials.create(new AccessToken("test-transport-access", Date.from(Instant.now().plusSeconds(600))));
        sender = new FcmHttpSender(rest, json, credentials, "test-project");
    }
    @AfterEach void close() { server.stop(0); workers.shutdownNow(); }

    @Test void sendsAuthenticatedUtf8AndEveryNavigationFieldOverTcp() {
        var result = sender.send("test-device-token", new PushSender.Message("정산 완료", "お問い合わせ",
                Map.of("notificationId", "12", "type", "SETTLEMENT_NOTICE", "targetType", "SETTLEMENT", "targetId", "31")));
        assertThat(result).isEqualTo(PushSender.Result.SENT);
        assertThat(path.get()).isEqualTo("/v1/projects/test-project/messages:send");
        assertThat(authorization.get()).isEqualTo("Bearer test-transport-access");
        assertThat(requestBody.get().at("/message/notification/title").asText()).isEqualTo("정산 완료");
        assertThat(requestBody.get().at("/message/notification/body").asText()).isEqualTo("お問い合わせ");
        assertThat(requestBody.get().at("/message/data/targetType").asText()).isEqualTo("SETTLEMENT");
        assertThat(requestBody.get().at("/message/data/targetId").asText()).isEqualTo("31");
        assertThat(requestBody.get().at("/message/token").asText()).isEqualTo("test-device-token");
    }
    @ParameterizedTest @ValueSource(ints = {400, 401, 403, 429, 500, 503})
    void temporaryOrConfigurationErrorsAreNotTokenDeletionSignals(int code) {
        status = code; response = "{\"error\":{\"status\":\"TEST_FAILURE\"}}";
        assertThat(sender.send("test-device-token", message())).isEqualTo(PushSender.Result.FAILED);
    }
    @Test void onlyExplicitUnregisteredErrorDeletesToken() {
        status = 404; response = "{\"error\":{\"details\":[{\"@type\":\"type.googleapis.com/google.firebase.fcm.v1.FcmError\",\"errorCode\":\"UNREGISTERED\"}]}}";
        assertThat(sender.send("test-device-token", message())).isEqualTo(PushSender.Result.UNREGISTERED);
        response = "{\"error\":{\"status\":\"NOT_FOUND\"}}";
        assertThat(sender.send("test-device-token", message())).isEqualTo(PushSender.Result.FAILED);
        response = "upstream unavailable";
        assertThat(sender.send("test-device-token", message())).isEqualTo(PushSender.Result.FAILED);
    }
    @Test void slowProviderFailsWithinConfiguredReadTimeout() {
        delay = 2000; long start = System.nanoTime();
        assertThat(sender.send("test-device-token", message())).isEqualTo(PushSender.Result.FAILED);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    }
    private PushSender.Message message() { return new PushSender.Message("알림", null, Map.of("type", "SUPPORT_ANSWER")); }
}
