package com.jogakbo.infrastructure.firebase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.jogakbo.domain.notification.service.PushSender;
import com.sun.net.httpserver.HttpServer;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import java.io.IOException;
import java.net.*;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.Date;
import java.util.concurrent.*;

/** Test-only FCM HTTP endpoint. Uses the production sender with synthetic OAuth and device tokens. */
public final class LoopbackFcmServer implements AutoCloseable {
    private final HttpServer server;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final BlockingQueue<JsonNode> messages = new LinkedBlockingQueue<>();
    private final ObjectMapper json = new ObjectMapper();
    public LoopbackFcmServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); server.setExecutor(workers);
        server.createContext("/v1/projects/test-project/messages:send", exchange -> {
            try (exchange) {
                if (!"Bearer loopback-test-access".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(401, -1); return;
                }
                messages.add(json.readTree(exchange.getRequestBody()).path("message"));
                byte[] body = "{\"name\":\"projects/test-project/messages/accepted\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length); exchange.getResponseBody().write(body);
            }
        }); server.start();
    }
    public PushSender sender() {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build());
        factory.setReadTimeout(Duration.ofSeconds(2));
        var client = RestClient.builder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).requestFactory(factory).build();
        var credentials = GoogleCredentials.create(new AccessToken("loopback-test-access", Date.from(Instant.now().plusSeconds(600))));
        return new FcmHttpSender(client, json, credentials, "test-project");
    }
    public JsonNode receive(Duration duration) throws InterruptedException { return messages.poll(duration.toMillis(), TimeUnit.MILLISECONDS); }
    public void reset() { messages.clear(); }
    @Override public void close() { server.stop(0); workers.shutdownNow(); }
}
