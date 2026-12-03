package com.jogakbo.domain.web3.chain;

import org.bouncycastle.jcajce.provider.digest.Keccak;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OperatorKeyTest {
    /** EIP-155 문서의 예시 거래. 키는 공개된 예시 값(0x46 반복)이며 실제 자금과 무관하다. */
    @Test void signsTheEip155ReferenceTransaction() {
        var key = OperatorKey.parse("0x" + "46".repeat(32));
        assertThat(key.address()).isEqualTo("0x9d8a62f656a8d1615c1294fd71e9cfb3e4855a4f");
        var signed = key.sign(1, BigInteger.valueOf(9), BigInteger.valueOf(20_000_000_000L), BigInteger.valueOf(21_000),
                "0x" + "35".repeat(20), BigInteger.TEN.pow(18), new byte[0]);
        assertThat(signed.raw()).isEqualTo("0xf86c098504a817c800825208943535353535353535353535353535353535353535880de0b6b3a7640000"
                + "8025a028ef61340bd939bc2195fe537567866003e1a15d3c71ff63e1590620aa636276a067cbe9d8997f761aecb703304b3800ccf555c9f3dc"
                + "64214b297fb1966a3b6d83");
        assertThat(signed.hash()).isEqualTo("0x" + hex(new Keccak.Digest256().digest(HexFormat.of().parseHex(signed.raw().substring(2)))));
    }

    @Test void rejectsMalformedKeysWithoutEchoingThem() {
        String wrong = "0x" + "ab".repeat(31);
        assertThatThrownBy(() -> OperatorKey.parse(wrong)).isInstanceOf(IllegalArgumentException.class)
                .satisfies(failure -> assertThat(failure.getMessage()).doesNotContain("abab"));
        assertThatThrownBy(() -> OperatorKey.parse("0x" + "0".repeat(64))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OperatorKey.parse("0x" + "f".repeat(64))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void encodesContractCallsAsStaticAndDynamicAbi() {
        String orderId = EscrowAbi.orderId(9100);
        String create = hex(EscrowCalls.createOrder(orderId, "0x" + "1".repeat(40), "0x" + "2".repeat(40),
                BigInteger.valueOf(11_500_000), 1_800_000_000L));
        assertThat(create).isEqualTo(selector("createOrder(bytes32,address,address,uint256,uint64)") + orderId.substring(2)
                + "0".repeat(24) + "1".repeat(40) + "0".repeat(24) + "2".repeat(40)
                + "%064x".formatted(11_500_000) + "%064x".formatted(1_800_000_000L));
        assertThat(hex(EscrowCalls.confirmShipment(orderId))).isEqualTo(selector("confirmShipment(bytes32)") + orderId.substring(2));
        // "빈 상자" = UTF-8 10바이트
        assertThat(hex(EscrowCalls.resolveDispute(orderId, true, "빈 상자"))).isEqualTo(
                selector("resolveDispute(bytes32,bool,string)") + orderId.substring(2) + "%064x".formatted(1)
                        + "%064x".formatted(96) + "%064x".formatted(10) + "ebb98820ec8381ec9e90" + "0".repeat(44));
    }

    @Test void decodesTheOrderStructAndRejectsUnknownShapes() {
        var absent = EscrowCalls.decodeOrder("0x" + "0".repeat(320));
        assertThat(absent.absent()).isTrue();
        var funded = EscrowCalls.decodeOrder("0x" + "0".repeat(24) + "1".repeat(40) + "0".repeat(24) + "2".repeat(40)
                + "%064x".formatted(5) + "%064x".formatted(7) + "%064x".formatted(2));
        assertThat(funded.state()).isEqualTo("FUNDED");
        assertThat(funded.buyer()).isEqualTo("0x" + "1".repeat(40));
        assertThat(funded.amount()).isEqualTo(BigInteger.valueOf(5));
        assertThat(funded.shipDeadline()).isEqualTo(7);
        assertThatThrownBy(() -> EscrowCalls.decodeOrder("0x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EscrowCalls.decodeOrder("0x" + "0".repeat(256) + "%064x".formatted(7)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static String selector(String signature) {
        return EscrowAbi.hash(signature).substring(2, 10);
    }

    private static String hex(byte[] value) {
        return HexFormat.of().formatHex(value);
    }
}
