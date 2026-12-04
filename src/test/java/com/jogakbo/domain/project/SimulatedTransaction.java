package com.jogakbo.domain.project;

import com.jogakbo.domain.web3.chain.EscrowAbi;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.ec.CustomNamedCurves;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.crypto.signers.ECDSASigner;
import org.bouncycastle.jcajce.provider.digest.Keccak;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/**
 * 모의 체인이 받은 서명 거래. 운영 코드와 별도로 RLP를 풀고 EIP-155 서명을 테스트 운영 키의 공개키로 검증한다.
 * 키는 EIP-155 문서의 예시 값(0x46 반복)이며 실제 자금과 무관하다.
 */
record SimulatedTransaction(String hash, BigInteger nonce, BigInteger gasPrice, String to, BigInteger value, String input,
                            String signedBy) {
    static final String TEST_OPERATOR_KEY = "0x" + "46".repeat(32);
    /** 역할이 없는 자동 구매확정 전용 시험 키. */
    static final String TEST_AUTO_CONFIRM_KEY = "0x" + "47".repeat(32);

    static SimulatedTransaction decode(String raw) {
        byte[] bytes = HexFormat.of().parseHex(raw.substring(2));
        List<byte[]> fields = list(bytes);
        if (fields.size() != 9) throw new IllegalStateException("not a legacy transaction");
        BigInteger v = number(fields.get(6));
        if (!v.equals(BigInteger.valueOf(84532 * 2 + 35)) && !v.equals(BigInteger.valueOf(84532 * 2 + 36))) {
            throw new IllegalStateException("wrong chain id");
        }
        var unsigned = new ArrayList<>(fields.subList(0, 6));
        unsigned.add(BigInteger.valueOf(84532).toByteArray());
        unsigned.add(new byte[0]);
        unsigned.add(new byte[0]);
        X9ECParameters curve = CustomNamedCurves.getByName("secp256k1");
        var domain = new ECDomainParameters(curve.getCurve(), curve.getG(), curve.getN(), curve.getH());
        byte[] digest = keccak(encode(unsigned));
        String signer = java.util.stream.Stream.of(TEST_OPERATOR_KEY, TEST_AUTO_CONFIRM_KEY).filter(key -> {
            var verifier = new ECDSASigner();
            verifier.init(false, new ECPublicKeyParameters(curve.getG().multiply(new BigInteger(key.substring(2), 16)), domain));
            return verifier.verifySignature(digest, number(fields.get(7)), number(fields.get(8)));
        }).findFirst().orElseThrow(() -> new IllegalStateException("bad signature"));
        return new SimulatedTransaction("0x" + HexFormat.of().formatHex(keccak(bytes)), number(fields.get(0)),
                number(fields.get(1)), EscrowAbi.address("0x" + HexFormat.of().formatHex(fields.get(3))),
                number(fields.get(4)), HexFormat.of().formatHex(fields.get(5)), signer);
    }

    private static byte[] keccak(byte[] input) {
        return new Keccak.Digest256().digest(input);
    }

    private static BigInteger number(byte[] value) {
        return value.length == 0 ? BigInteger.ZERO : new BigInteger(1, value);
    }

    private static List<byte[]> list(byte[] raw) {
        int first = raw[0] & 0xff;
        int offset = first <= 0xf7 ? 1 : 1 + first - 0xf7;
        var items = new ArrayList<byte[]>();
        while (offset < raw.length) {
            int head = raw[offset] & 0xff;
            int start;
            int length;
            if (head < 0x80) {
                start = offset;
                length = 1;
            } else if (head <= 0xb7) {
                start = offset + 1;
                length = head - 0x80;
            } else {
                int size = head - 0xb7;
                start = offset + 1 + size;
                length = number(Arrays.copyOfRange(raw, offset + 1, start)).intValueExact();
            }
            items.add(Arrays.copyOfRange(raw, start, start + length));
            offset = start + length;
        }
        return items;
    }

    private static byte[] encode(List<byte[]> items) {
        var body = new ByteArrayOutputStream();
        for (byte[] item : items) {
            if (item.length == 1 && (item[0] & 0xff) < 0x80) body.writeBytes(item);
            else body.writeBytes(prefixed(0x80, item));
        }
        return prefixed(0xc0, body.toByteArray());
    }

    private static byte[] prefixed(int offset, byte[] body) {
        var out = new ByteArrayOutputStream();
        if (body.length <= 55) out.write(offset + body.length);
        else {
            byte[] length = BigInteger.valueOf(body.length).toByteArray();
            if (length[0] == 0) length = Arrays.copyOfRange(length, 1, length.length);
            out.write(offset + 55 + length.length);
            out.writeBytes(length);
        }
        out.writeBytes(body);
        return out.toByteArray();
    }
}
