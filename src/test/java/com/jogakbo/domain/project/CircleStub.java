package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Circle 사용자 제어형 지갑 API 모의. 실제 Circle 호출 · 지갑 · 키는 쓰지 않는다. */
class CircleStub {
    static final String API_KEY = "TEST_API_KEY:stub:stub";
    private static final String USDC = "0x036CbD53842c5426634e7929541eC2318f3dCF7e";

    private final ObjectMapper json = new ObjectMapper();
    final Set<String> users = ConcurrentHashMap.newKeySet();
    final Set<String> initialized = ConcurrentHashMap.newKeySet();
    /** userToken → 지갑. */
    final Map<String, Wallet> wallets = new ConcurrentHashMap<>();
    final Map<String, List<Map<String, Object>>> transactions = new ConcurrentHashMap<>();
    final List<JsonNode> challenges = new CopyOnWriteArrayList<>();
    private final AtomicInteger sequence = new AtomicInteger();

    record Wallet(String id, String address, String usdc, String eth) {}

    record Answer(int status, byte[] body) {}

    Answer reply(String method, URI uri, Map<String, List<String>> headers, byte[] body) throws IOException {
        if (!first(headers, "Authorization").equals("Bearer " + API_KEY)) return error(401, 401);
        String path = uri.getPath().substring("/v1/w3s".length());
        String token = first(headers, "X-User-Token");
        JsonNode request = body.length == 0 ? json.createObjectNode() : json.readTree(body);
        if (!token.isEmpty() && token.startsWith("expired")) return error(401, 155105);
        if (path.equals("/users")) {
            return users.add(request.path("userId").asText()) ? data(201, Map.of()) : error(409, 155101);
        }
        if (path.equals("/users/token")) {
            return data(200, Map.of("userToken", "pin-" + request.path("userId").asText(), "encryptionKey", "stub-encryption"));
        }
        if (path.equals("/users/email/token")) {
            return data(200, Map.of("deviceToken", "device", "deviceEncryptionKey", "device-key", "otpToken", "otp"));
        }
        if (path.equals("/user/initialize")) {
            return initialized.add(token) ? data(201, Map.of("challengeId", next("init"))) : error(409, 155106);
        }
        if (path.equals("/wallets")) {
            var wallet = wallets.get(token);
            return data(200, Map.of("wallets", wallet == null ? List.of() : List.of(Map.of("id", wallet.id(),
                    "address", wallet.address(), "blockchain", "BASE-SEPOLIA", "accountType", "EOA"))));
        }
        var wallet = wallets.get(token);
        if (path.endsWith("/balances")) {
            var rows = new ArrayList<Map<String, Object>>();
            rows.add(Map.of("amount", wallet.eth(), "token", Map.of("id", "eth-token", "isNative", true)));
            rows.add(Map.of("amount", wallet.usdc(), "token", Map.of("id", "usdc-token", "tokenAddress", USDC, "isNative", false)));
            rows.add(Map.of("amount", "999", "token", Map.of("id", "other-token", "tokenAddress", "0x" + "9".repeat(40), "isNative", false)));
            return data(200, Map.of("tokenBalances", rows));
        }
        if (path.equals("/transactions")) {
            return data(200, Map.of("transactions", transactions.getOrDefault(wallet.id(), List.of())));
        }
        if (path.equals("/user/transactions/contractExecution")) {
            if (wallet == null) return error(403, 155105);
            var recorded = (com.fasterxml.jackson.databind.node.ObjectNode) request;
            String challenge = next("challenge");
            recorded.put("challengeId", challenge);
            recorded.put("userToken", token);
            challenges.add(recorded);
            return data(201, Map.of("challengeId", challenge));
        }
        return error(404, 404);
    }

    /** 지갑 주인이 만든 챌린지의 계약 함수 이름(만든 순서). */
    List<String> signatures(String userToken) {
        return challenges.stream().filter(row -> row.path("userToken").asText().equals(userToken))
                .map(row -> row.path("abiFunctionSignature").asText()).toList();
    }

    private String next(String kind) {
        return kind + "-" + sequence.incrementAndGet();
    }

    private static String first(Map<String, List<String>> headers, String name) {
        return headers.entrySet().stream().filter(header -> header.getKey().equalsIgnoreCase(name))
                .map(header -> header.getValue().getFirst()).findFirst().orElse("");
    }

    private Answer data(int status, Map<String, ?> data) throws IOException {
        return new Answer(status, json.writeValueAsBytes(Map.of("data", data)));
    }

    private Answer error(int status, int code) throws IOException {
        return new Answer(status, json.writeValueAsBytes(Map.of("code", code, "message", "stub")));
    }
}
