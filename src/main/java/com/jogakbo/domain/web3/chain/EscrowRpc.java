package com.jogakbo.domain.web3.chain;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.math.BigInteger;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class EscrowRpc {
    private final Web3Settings settings;
    private final RestClient client;
    private final AtomicLong ids = new AtomicLong();
    private volatile String passContract;
    public EscrowRpc(Web3Settings settings, RestClient.Builder builder) {
        this.settings = settings;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        client = builder.requestFactory(factory).build();
    }

    private JsonNode call(String method, List<?> params) {
        return call(method, params, false);
    }

    private JsonNode call(String method, List<?> params, boolean nullable) {
        if (!settings.enabled()) throw unavailable();
        try {
            long id = ids.incrementAndGet();
            JsonNode response = client.post().uri(settings.rpcUrl()).body(Map.of("jsonrpc", "2.0", "id", id,
                    "method", method, "params", params)).retrieve().body(JsonNode.class);
            if (response == null || !"2.0".equals(response.path("jsonrpc").asText())
                    || !response.path("id").isIntegralNumber() || response.path("id").asLong() != id
                    || response.hasNonNull("error") || !(nullable ? response.has("result") : response.hasNonNull("result")))
                throw unavailable();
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

    /** 계약의 현재(latest) 주문 값. 확인 블록 전 상태가 섞일 수 있어 결제 상태 확정에는 쓰지 않는다. */
    public EscrowCalls.ChainOrder order(String orderId) {
        return order(orderId, "latest");
    }

    public EscrowCalls.ChainOrder orderAt(String orderId, long block) {
        return order(orderId, hex(block));
    }

    private EscrowCalls.ChainOrder order(String orderId, String tag) {
        try {
            return EscrowCalls.decodeOrder(call("eth_call", List.of(Map.of("to", settings.escrow(),
                    "data", data(EscrowCalls.getOrder(orderId))), tag)).asText());
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    /** 탑승권 계약 주소. 설정이 없으면 에스크로의 boardingPass() 를 읽는다. 탑승권이 없는 계약이거나 읽지 못하면 빈 값. */
    public Optional<String> boardingPass() {
        if (!settings.boardingPass().isEmpty()) return Optional.of(settings.boardingPass());
        if (passContract == null) {
            try {
                passContract = EscrowCalls.decodeAddressResult(call("eth_call", List.of(Map.of("to", settings.escrow(),
                        "data", data(EscrowCalls.boardingPass())), "latest")).asText());
            } catch (RuntimeException failure) { return Optional.empty(); }
        }
        return Optional.of(passContract);
    }

    /** 탑승권의 tokenURI. 계약에 baseURI 가 없거나 읽지 못하면 빈 값. */
    public Optional<String> tokenUri(String contract, String orderId) {
        try {
            String uri = EscrowCalls.decodeString(call("eth_call", List.of(Map.of("to", contract,
                    "data", data(EscrowCalls.tokenUri(orderId))), "latest")).asText());
            return uri.isEmpty() ? Optional.empty() : Optional.of(uri);
        } catch (RuntimeException failure) { return Optional.empty(); }
    }

    public long latestBlockNumber() {
        try { return EscrowAbi.quantity(call("eth_blockNumber", List.of()).asText()).longValueExact(); }
        catch (RuntimeException failure) { throw unavailable(); }
    }

    public BigInteger pendingNonce(String address) {
        try { return EscrowAbi.quantity(call("eth_getTransactionCount", List.of(address, "pending")).asText()); }
        catch (RuntimeException failure) { throw unavailable(); }
    }

    public BigInteger gasPrice() {
        try { return EscrowAbi.quantity(call("eth_gasPrice", List.of()).asText()); }
        catch (RuntimeException failure) { throw unavailable(); }
    }

    /** 계약이 되돌릴 거래는 여기서 오류가 나 전송하지 않는다. */
    public BigInteger estimateGas(String from, byte[] input) {
        try {
            return EscrowAbi.quantity(call("eth_estimateGas",
                    List.of(Map.of("from", from, "to", settings.escrow(), "data", data(input)))).asText());
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    public void sendRawTransaction(String raw, String expectedHash) {
        try {
            if (!expectedHash.equalsIgnoreCase(call("eth_sendRawTransaction", List.of(raw)).asText())) throw unavailable();
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    /** 아직 블록에 담기지 않았으면 빈 값. */
    public Optional<Receipt> receipt(String txHash) {
        try {
            JsonNode receipt = call("eth_getTransactionReceipt", List.of(EscrowAbi.bytes32(txHash)), true);
            if (receipt.isNull()) return Optional.empty();
            return Optional.of(new Receipt(EscrowAbi.quantity(receipt.path("status").asText()).signum() == 1,
                    EscrowAbi.quantity(receipt.path("blockNumber").asText()).longValueExact()));
        } catch (RuntimeException failure) { throw unavailable(); }
    }

    private static String data(byte[] input) { return "0x" + HexFormat.of().formatHex(input); }
    private static String hex(long value) { return "0x" + Long.toHexString(value); }
    private static CustomException unavailable() { return new CustomException(Web3ErrorCode.UNAVAILABLE); }
    public record Block(String hash, Instant time) {}
    public record Receipt(boolean success, long blockNumber) {}
}
