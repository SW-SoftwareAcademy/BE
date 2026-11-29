package com.jogakbo.domain.web3.chain;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class EscrowRpc {
    private final Web3Settings settings;
    private final RestClient client;
    private final AtomicLong ids = new AtomicLong();
    public EscrowRpc(Web3Settings settings, RestClient.Builder builder) {
        this.settings = settings;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        client = builder.requestFactory(factory).build();
    }

    private JsonNode call(String method, List<?> params) {
        if (!settings.enabled()) throw unavailable();
        try {
            long id = ids.incrementAndGet();
            JsonNode response = client.post().uri(settings.rpcUrl()).body(Map.of("jsonrpc", "2.0", "id", id,
                    "method", method, "params", params)).retrieve().body(JsonNode.class);
            if (response == null || !"2.0".equals(response.path("jsonrpc").asText())
                    || !response.path("id").isIntegralNumber() || response.path("id").asLong() != id
                    || response.hasNonNull("error") || !response.hasNonNull("result")) throw unavailable();
            return response.get("result");
        } catch (RuntimeException failure) {
            // RPC URL may contain credentials. Never expose request exceptions or provider bodies.
            throw unavailable();
        }
    }

    public long confirmedHead() {
        try {
            if (!EscrowAbi.quantity(call("eth_chainId", List.of()).asText()).equals(java.math.BigInteger.valueOf(Web3Settings.CHAIN_ID)))
                throw unavailable();
            String selector = EscrowAbi.hash("usdc()").substring(0, 10);
            String token = call("eth_call", List.of(Map.of("to", settings.escrow(), "data", selector), "latest")).asText();
            if (!token.equalsIgnoreCase("0x" + "0".repeat(24) + settings.usdc().substring(2))) throw unavailable();
            return Math.subtractExact(EscrowAbi.quantity(call("eth_blockNumber", List.of()).asText()).longValueExact(), Web3Settings.CONFIRMATIONS);
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    public Block block(long number) {
        try {
            JsonNode block = call("eth_getBlockByNumber", List.of(hex(number), false));
            if (EscrowAbi.quantity(block.path("number").asText()).longValueExact() != number) throw unavailable();
            return new Block(EscrowAbi.bytes32(block.path("hash").asText()),
                    Instant.ofEpochSecond(EscrowAbi.quantity(block.path("timestamp").asText()).longValueExact()));
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    public Instant latestTime() {
        try { return block(EscrowAbi.quantity(call("eth_blockNumber", List.of()).asText()).longValueExact()).time(); }
        catch(RuntimeException failure){throw unavailable();}
    }

    public List<EscrowAbi.Event> events(String orderId, long from, long to) {
        try {
            if (from < 0 || to < from || to - from >= 2000) throw unavailable();
            JsonNode logs = call("eth_getLogs", List.of(Map.of("address", settings.escrow(), "fromBlock", hex(from),
                    "toBlock", hex(to), "topics", java.util.Arrays.asList(null, EscrowAbi.bytes32(orderId)))));
            if (!logs.isArray() || logs.size() > 10000) throw unavailable();
            var result = new ArrayList<EscrowAbi.Event>();
            for (JsonNode log : logs) {
                var event = EscrowAbi.decode(log);
                if (event == null) continue;
                if (!event.contract().equals(settings.escrow()) || !event.orderId().equals(orderId)
                        || event.blockNumber() < from || event.blockNumber() > to) throw unavailable();
                result.add(event);
            }
            result.sort(java.util.Comparator.comparingLong(EscrowAbi.Event::blockNumber).thenComparingLong(EscrowAbi.Event::logIndex));
            return List.copyOf(result);
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    private static String hex(long value) { return "0x" + Long.toHexString(value); }
    private static CustomException unavailable() { return new CustomException(Web3ErrorCode.UNAVAILABLE); }
    public record Block(String hash, Instant time) {}
}
