package com.jogakbo.domain.web3.chain;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.util.Arrays;

/** 운영 지갑 거래 직렬화에 필요한 최소 RLP 인코더(Ethereum Yellow Paper 부록 B). */
final class Rlp {
    private Rlp() {}

    static byte[] bytes(byte[] value) {
        if (value.length == 1 && (value[0] & 0xff) < 0x80) return value.clone();
        return prefixed(0x80, value);
    }

    /** 정수는 앞의 0 바이트를 뺀 big-endian으로 쓰고 0은 빈 문자열이다. */
    static byte[] number(BigInteger value) {
        if (value.signum() < 0) throw new IllegalArgumentException("Negative RLP integer");
        return bytes(unsigned(value));
    }

    /** 이미 인코딩한 항목들을 목록으로 묶는다. */
    static byte[] list(byte[]... items) {
        var body = new ByteArrayOutputStream();
        for (byte[] item : items) body.writeBytes(item);
        return prefixed(0xc0, body.toByteArray());
    }

    static byte[] unsigned(BigInteger value) {
        if (value.signum() == 0) return new byte[0];
        byte[] raw = value.toByteArray();
        return raw[0] == 0 ? Arrays.copyOfRange(raw, 1, raw.length) : raw;
    }

    private static byte[] prefixed(int offset, byte[] body) {
        var out = new ByteArrayOutputStream();
        if (body.length <= 55) {
            out.write(offset + body.length);
        } else {
            byte[] length = unsigned(BigInteger.valueOf(body.length));
            out.write(offset + 55 + length.length);
            out.writeBytes(length);
        }
        out.writeBytes(body);
        return out.toByteArray();
    }
}
