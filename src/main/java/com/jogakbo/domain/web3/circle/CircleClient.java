package com.jogakbo.domain.web3.circle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Circle 사용자 제어형 지갑 서버 API. 테스트넷 키(TEST_API_KEY:)만 받는다.
 * API 키 · userToken · encryptionKey · 공급사 응답 본문은 로그와 예외에 남기지 않는다.
 * 서버는 구매자 대신 서명하지 않고 승인 요청(챌린지)만 만든다.
 */
@Slf4j
@Component
public class CircleClient {
    public static final String BLOCKCHAIN = "BASE-SEPOLIA";
    private static final String BASE = "https://api.circle.com/v1/w3s";
    private static final String ACCOUNT_TYPE = "EOA";
    private static final int USER_EXISTS = 155101;
    private static final int ALREADY_INITIALIZED = 155106;
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9-]{1,100}");
    private static final Pattern USER_TOKEN = Pattern.compile("[\\x21-\\x7E]{1,8192}");

    private final String apiKey;
    private final ObjectMapper json;
    private final RestClient client;

    public CircleClient(@Value("${CIRCLE_API_KEY:}") String apiKey, ObjectMapper json, RestClient.Builder builder) {
        this.apiKey = apiKey.strip();
        if (!this.apiKey.isEmpty() && !this.apiKey.startsWith("TEST_API_KEY:")) {
            throw new IllegalArgumentException("CIRCLE_API_KEY must be a testnet key (TEST_API_KEY:...)");
        }
        this.json = json;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(15));
        this.client = builder.requestFactory(factory).build();
    }

    public boolean configured() {
        return !apiKey.isEmpty();
    }

    public void requireConfigured() {
        if (!configured()) throw new Web3Exception(Web3ErrorCode.UNAVAILABLE, "지갑 서비스가 아직 설정되지 않았어요.");
    }

    /** PIN 방식 지갑 로그인: 회원별 Circle 사용자를 만들고(있으면 그대로) 60분 토큰을 받는다. */
    public Session pinSession(String userId) {
        Reply created = exchange(HttpMethod.POST, "/users", null, Map.of("userId", userId));
        if (!created.successful() && created.code() != USER_EXISTS) throw failure(created, false);
        JsonNode data = data(exchange(HttpMethod.POST, "/users/token", null, Map.of("userId", userId)), false);
        return new Session(text(data, "userToken"), text(data, "encryptionKey"));
    }

    public EmailSession emailToken(String email, String deviceId) {
        JsonNode data = data(exchange(HttpMethod.POST, "/users/email/token", null,
                Map.of("idempotencyKey", UUID.randomUUID().toString(), "email", email, "deviceId", deviceId)), false);
        return new EmailSession(text(data, "deviceToken"), text(data, "deviceEncryptionKey"), text(data, "otpToken"));
    }

    /** 지갑 만들기 챌린지. 이미 만든 사용자면 빈 값. */
    public Optional<String> initializeUser(String userToken) {
        Reply reply = exchange(HttpMethod.POST, "/user/initialize", requireToken(userToken),
                Map.of("idempotencyKey", UUID.randomUUID().toString(), "accountType", ACCOUNT_TYPE,
                        "blockchains", List.of(BLOCKCHAIN)));
        if (reply.code() == ALREADY_INITIALIZED) return Optional.empty();
        return Optional.of(text(data(reply, true), "challengeId"));
    }

    public Optional<Wallet> wallet(String userToken) {
        JsonNode wallets = data(exchange(HttpMethod.GET, "/wallets?blockchain=" + BLOCKCHAIN, requireToken(userToken), null), true)
                .path("wallets");
        if (!wallets.isArray()) throw new Web3Exception(Web3ErrorCode.CIRCLE_ERROR);
        for (JsonNode wallet : wallets) {
            if (!BLOCKCHAIN.equals(wallet.path("blockchain").asText())) continue;
            String address = text(wallet, "address");
            if (!address.matches("0[xX][0-9a-fA-F]{40}")) throw new Web3Exception(Web3ErrorCode.CIRCLE_ERROR);
            return Optional.of(new Wallet(identifier(text(wallet, "id")), address, BLOCKCHAIN,
                    wallet.path("accountType").asText(ACCOUNT_TYPE)));
        }
        return Optional.empty();
    }

    public List<TokenBalance> balances(String userToken, String walletId) {
        JsonNode balances = data(exchange(HttpMethod.GET, "/wallets/" + identifier(walletId) + "/balances?includeAll=true",
                requireToken(userToken), null), true).path("tokenBalances");
        var result = new ArrayList<TokenBalance>();
        for (JsonNode balance : balances) {
            JsonNode token = balance.path("token");
            result.add(new TokenBalance(balance.path("amount").asText(null), token.path("id").asText(null),
                    token.path("tokenAddress").asText(null), token.path("isNative").asBoolean(false)));
        }
        return result;
    }

    /** 지갑 거래 기록(최근 순, 최대 50건). */
    public List<Transaction> transactions(String userToken, String walletId) {
        JsonNode rows = data(exchange(HttpMethod.GET, "/transactions?walletIds=" + identifier(walletId)
                + "&blockchain=" + BLOCKCHAIN + "&pageSize=50", requireToken(userToken), null), true).path("transactions");
        var result = new ArrayList<Transaction>();
        for (JsonNode row : rows) {
            result.add(new Transaction(row.path("txHash").asText(null), row.path("state").asText(""),
                    row.path("operation").asText(null), row.path("transactionType").asText(null),
                    row.path("tokenId").asText(null), row.path("amounts").path(0).asText(null),
                    row.path("createDate").asText(null)));
        }
        return result;
    }

    /** 구매자가 앱에서 PIN 으로 승인할 계약 실행 챌린지. */
    public String contractChallenge(String userToken, String walletId, String contractAddress, String signature,
                                    List<String> parameters) {
        var body = new LinkedHashMap<String, Object>();
        body.put("idempotencyKey", UUID.randomUUID().toString());
        body.put("walletId", identifier(walletId));
        body.put("contractAddress", contractAddress);
        body.put("abiFunctionSignature", signature);
        body.put("abiParameters", parameters);
        body.put("feeLevel", "MEDIUM");
        return text(data(exchange(HttpMethod.POST, "/user/transactions/contractExecution", requireToken(userToken), body), true),
                "challengeId");
    }

    private String requireToken(String userToken) {
        if (userToken == null || !USER_TOKEN.matcher(userToken).matches()) {
            throw new Web3Exception(Web3ErrorCode.CIRCLE_TOKEN_EXPIRED, "지갑 로그인이 필요해요.");
        }
        return userToken;
    }

    private Reply exchange(HttpMethod method, String path, String userToken, Object body) {
        requireConfigured();
        try {
            var request = client.method(method).uri(BASE + path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey);
            if (userToken != null) request.header("X-User-Token", userToken);
            if (body != null) request.contentType(MediaType.APPLICATION_JSON).body(body);
            return request.exchange((sent, response) -> {
                byte[] raw = response.getBody().readNBytes(2 * 1024 * 1024);
                JsonNode parsed;
                try {
                    parsed = json.readTree(raw);
                } catch (java.io.IOException unreadable) {
                    parsed = json.missingNode();
                }
                return new Reply(response.getStatusCode().value(), parsed == null ? json.missingNode() : parsed);
            });
        } catch (Web3Exception known) {
            throw known;
        } catch (RuntimeException failure) {
            // 요청 예외에는 헤더·본문이 섞일 수 있어 종류만 남긴다.
            log.warn("Circle 연결 실패: {}", failure.getClass().getSimpleName());
            throw new Web3Exception(Web3ErrorCode.CIRCLE_ERROR);
        }
    }

    private JsonNode data(Reply reply, boolean withUserToken) {
        if (reply.successful() && reply.body().path("data").isObject()) return reply.body().path("data");
        throw failure(reply, withUserToken);
    }

    private static Web3Exception failure(Reply reply, boolean withUserToken) {
        if (withUserToken && (reply.status() == 401 || reply.status() == 403)) {
            return new Web3Exception(Web3ErrorCode.CIRCLE_TOKEN_EXPIRED);
        }
        log.warn("Circle 오류 응답: status={} code={}", reply.status(), reply.code());
        return new Web3Exception(Web3ErrorCode.CIRCLE_ERROR);
    }

    private static String text(JsonNode node, String field) {
        String value = node.path(field).asText("");
        if (value.isBlank()) throw new Web3Exception(Web3ErrorCode.CIRCLE_ERROR);
        return value;
    }

    private static String identifier(String value) {
        if (value == null || !IDENTIFIER.matcher(value).matches()) throw new Web3Exception(Web3ErrorCode.CIRCLE_ERROR);
        return value;
    }

    private record Reply(int status, JsonNode body) {
        boolean successful() {
            return status >= 200 && status < 300;
        }

        int code() {
            return body.path("code").asInt(0);
        }
    }

    public record Session(String userToken, String encryptionKey) {
        @Override
        public String toString() {
            return "Session[redacted]";
        }
    }

    public record EmailSession(String deviceToken, String deviceEncryptionKey, String otpToken) {
        @Override
        public String toString() {
            return "EmailSession[redacted]";
        }
    }

    public record Wallet(String walletId, String address, String blockchain, String accountType) {}
    public record TokenBalance(String amount, String tokenId, String tokenAddress, boolean nativeToken) {}
    public record Transaction(String txHash, String state, String operation, String transactionType, String tokenId,
                              String amount, String createDate) {}
}
