package com.jogakbo.domain.web3.chain;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;

/** JogakboEscrow 호출 데이터의 ABI 인코딩과 getOrder 응답 해석. */
public final class EscrowCalls {
    /** 계약 State 와 같은 순서. */
    private static final String[] STATES = {"NONE", "CREATED", "FUNDED", "SHIPPED", "DISPUTED", "RELEASED", "REFUNDED"};

    private EscrowCalls() {}

    public static byte[] createOrder(String orderId, String buyer, String artist, BigInteger amount, long shipDeadline) {
        return join(selector("createOrder(bytes32,address,address,uint256,uint64)"), word(orderId), addressWord(buyer),
                addressWord(artist), word(amount), word(BigInteger.valueOf(shipDeadline)));
    }

    public static byte[] confirmShipment(String orderId) {
        return join(selector("confirmShipment(bytes32)"), word(orderId));
    }

    public static byte[] resolveDispute(String orderId, boolean refundToBuyer, String reason) {
        byte[] text = reason.getBytes(StandardCharsets.UTF_8);
        byte[] padded = Arrays.copyOf(text, (text.length + 31) / 32 * 32);
        return join(selector("resolveDispute(bytes32,bool,string)"), word(orderId),
                word(refundToBuyer ? BigInteger.ONE : BigInteger.ZERO), word(BigInteger.valueOf(96)),
                word(BigInteger.valueOf(text.length)), padded);
    }

    public static byte[] getOrder(String orderId) {
        return join(selector("getOrder(bytes32)"), word(orderId));
    }

    /** getOrder 는 정적 필드만 있는 구조체라 5개 워드가 그대로 온다. */
    public static ChainOrder decodeOrder(String result) {
        if (result == null || !result.matches("0x[0-9a-fA-F]{320}")) {
            throw new IllegalArgumentException("Invalid getOrder result");
        }
        BigInteger state = number(result, 4);
        if (state.bitLength() > 8 || state.intValue() >= STATES.length) throw new IllegalArgumentException("Unknown state");
        if (state.signum() == 0) return new ChainOrder(null, null, BigInteger.ZERO, 0, STATES[0]);
        return new ChainOrder(decodeAddress(result, 0), decodeAddress(result, 1), number(result, 2),
                number(result, 3).longValueExact(), STATES[state.intValue()]);
    }

    private static BigInteger number(String result, int index) {
        return new BigInteger(result.substring(2 + index * 64, 2 + (index + 1) * 64), 16);
    }

    private static String decodeAddress(String result, int index) {
        String value = result.substring(2 + index * 64, 2 + (index + 1) * 64);
        if (!value.substring(0, 24).equals("0".repeat(24))) throw new IllegalArgumentException("Invalid address word");
        return EscrowAbi.address("0x" + value.substring(24));
    }

    private static byte[] selector(String signature) {
        return HexFormat.of().parseHex(EscrowAbi.hash(signature).substring(2, 10));
    }

    private static byte[] word(String bytes32) {
        return HexFormat.of().parseHex(EscrowAbi.bytes32(bytes32).substring(2));
    }

    private static byte[] addressWord(String address) {
        return word("0x" + "0".repeat(24) + EscrowAbi.address(address).substring(2));
    }

    private static byte[] word(BigInteger value) {
        if (value.signum() < 0 || value.bitLength() > 256) throw new IllegalArgumentException("Invalid uint256");
        byte[] raw = Rlp.unsigned(value);
        byte[] result = new byte[32];
        System.arraycopy(raw, 0, result, 32 - raw.length, raw.length);
        return result;
    }

    private static byte[] join(byte[]... parts) {
        var out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.writeBytes(part);
        return out.toByteArray();
    }

    public record ChainOrder(String buyer, String artist, BigInteger amount, long shipDeadline, String state) {
        public boolean absent() {
            return "NONE".equals(state);
        }
    }
}
