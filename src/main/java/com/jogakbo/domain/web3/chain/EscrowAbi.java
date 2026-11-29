package com.jogakbo.domain.web3.chain;

import com.fasterxml.jackson.databind.JsonNode;
import org.bouncycastle.jcajce.provider.digest.Keccak;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;

/** JogakboEscrow.sol @ 2238cce의 ABI. Ethereum Keccak-256은 NIST SHA3-256과 다르다. */
public final class EscrowAbi {
    private EscrowAbi() {}
    public enum Kind { CREATED, DEPOSITED, SHIPPED, RELEASED, REFUNDED, DISPUTED }
    private static final Map<String, Kind> EVENTS = Map.of(
            hash("OrderCreated(bytes32,address,address,uint256,uint64)"), Kind.CREATED,
            hash("Deposited(bytes32,address,uint256)"), Kind.DEPOSITED,
            hash("ShipmentConfirmed(bytes32)"), Kind.SHIPPED,
            hash("Released(bytes32,address,uint256)"), Kind.RELEASED,
            hash("Refunded(bytes32,address,uint256)"), Kind.REFUNDED,
            hash("DisputeOpened(bytes32,address)"), Kind.DISPUTED);

    public static String hash(String input) {
        return "0x" + HexFormat.of().formatHex(new Keccak.Digest256().digest(input.getBytes(StandardCharsets.UTF_8)));
    }

    public static String orderId(long participationId) {
        if (participationId <= 0) throw new IllegalArgumentException("Invalid participation ID");
        return hash("jogakbo:participation:" + participationId);
    }

    public static String address(String input) {
        if (input == null || !input.matches("0[xX][0-9a-fA-F]{40}") || input.substring(2).matches("0{40}"))
            throw new IllegalArgumentException("Invalid address");
        return "0x" + input.substring(2).toLowerCase(java.util.Locale.ROOT);
    }

    public static String bytes32(String input) {
        if (input == null || !input.matches("0x[0-9a-fA-F]{64}")) throw new IllegalArgumentException("Invalid bytes32");
        return input.toLowerCase(java.util.Locale.ROOT);
    }

    private static String topicAddress(String input) {
        String value = bytes32(input);
        if (!value.substring(2, 26).equals("0".repeat(24))) throw new IllegalArgumentException("Invalid indexed address");
        return address("0x" + value.substring(26));
    }

    public static BigInteger quantity(String input) {
        if (input == null || !input.matches("0x(?:0|[1-9a-fA-F][0-9a-fA-F]*)"))
            throw new IllegalArgumentException("Invalid RPC quantity");
        return new BigInteger(input.substring(2), 16);
    }

    public static Event decode(JsonNode log) {
        JsonNode topics = log.path("topics");
        if (!topics.isArray() || topics.isEmpty()) throw new IllegalArgumentException("Missing topics");
        Kind kind = EVENTS.get(bytes32(topics.get(0).asText()));
        if (kind == null) return null;
        int expected = kind == Kind.CREATED ? 4 : kind == Kind.SHIPPED ? 2 : 3;
        if (topics.size() != expected) throw new IllegalArgumentException("Invalid topic count");
        String data = log.path("data").asText();
        int words = kind == Kind.CREATED ? 2 : kind == Kind.DEPOSITED || kind == Kind.RELEASED || kind == Kind.REFUNDED ? 1 : 0;
        if (!data.matches("0x[0-9a-fA-F]{" + words * 64 + "}")) throw new IllegalArgumentException("Invalid ABI data");
        if (!log.path("removed").isBoolean() || log.path("removed").asBoolean()) throw new IllegalArgumentException("Removed/unconfirmed log");
        BigInteger amount = words == 0 ? null : new BigInteger(data.substring(2, 66), 16);
        if (amount != null && amount.signum() <= 0) throw new IllegalArgumentException("Invalid amount");
        BigInteger deadline = kind == Kind.CREATED ? new BigInteger(data.substring(66), 16) : null;
        if (deadline != null && deadline.bitLength() > 64) throw new IllegalArgumentException("Invalid uint64");
        return new Event(kind, address(log.path("address").asText()), bytes32(topics.get(1).asText()),
                expected >= 3 ? topicAddress(topics.get(2).asText()) : null,
                kind == Kind.CREATED ? topicAddress(topics.get(3).asText()) : null,
                amount, deadline, bytes32(log.path("transactionHash").asText()),
                quantity(log.path("logIndex").asText()).longValueExact(),
                quantity(log.path("blockNumber").asText()).longValueExact(), bytes32(log.path("blockHash").asText()));
    }

    public record Event(Kind kind, String contract, String orderId, String actor, String artist,
                        BigInteger amount, BigInteger shipDeadline, String txHash, long logIndex,
                        long blockNumber, String blockHash) {}
}
