package com.jogakbo.domain.web3.chain;

import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.digests.SHA256Digest;
import org.bouncycastle.crypto.ec.CustomNamedCurves;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.signers.ECDSASigner;
import org.bouncycastle.crypto.signers.HMacDSAKCalculator;
import org.bouncycastle.jcajce.provider.digest.Keccak;
import org.bouncycastle.math.ec.ECPoint;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * 운영 지갑 개인키. EIP-155 legacy 거래를 서명한다(결정적 k = RFC 6979, low-s).
 * 곡선 연산은 BouncyCastle에 맡긴다. 키 값은 예외 메시지·toString에 넣지 않는다.
 */
public final class OperatorKey {
    private static final X9ECParameters CURVE = CustomNamedCurves.getByName("secp256k1");
    private static final ECDomainParameters DOMAIN =
            new ECDomainParameters(CURVE.getCurve(), CURVE.getG(), CURVE.getN(), CURVE.getH());
    private static final BigInteger HALF_N = CURVE.getN().shiftRight(1);

    private final BigInteger secret;
    private final ECPoint publicPoint;
    private final String address;

    private OperatorKey(BigInteger secret) {
        this.secret = secret;
        this.publicPoint = CURVE.getG().multiply(secret).normalize();
        byte[] encoded = publicPoint.getEncoded(false);
        byte[] digest = keccak(Arrays.copyOfRange(encoded, 1, encoded.length));
        this.address = "0x" + HexFormat.of().formatHex(digest, 12, 32);
    }

    public static OperatorKey parse(String hex) {
        if (hex == null || !hex.matches("0x[0-9a-fA-F]{64}")) throw invalid();
        var value = new BigInteger(hex.substring(2), 16);
        if (value.signum() == 0 || value.compareTo(CURVE.getN()) >= 0) throw invalid();
        return new OperatorKey(value);
    }

    public String address() {
        return address;
    }

    public SignedTransaction sign(long chainId, BigInteger nonce, BigInteger gasPrice, BigInteger gasLimit,
                                  String to, BigInteger value, byte[] data) {
        byte[] target = HexFormat.of().parseHex(EscrowAbi.address(to).substring(2));
        byte[] unsigned = Rlp.list(Rlp.number(nonce), Rlp.number(gasPrice), Rlp.number(gasLimit), Rlp.bytes(target),
                Rlp.number(value), Rlp.bytes(data), Rlp.number(BigInteger.valueOf(chainId)),
                Rlp.number(BigInteger.ZERO), Rlp.number(BigInteger.ZERO));
        byte[] hash = keccak(unsigned);

        var signer = new ECDSASigner(new HMacDSAKCalculator(new SHA256Digest()));
        signer.init(true, new ECPrivateKeyParameters(secret, DOMAIN));
        BigInteger[] signature = signer.generateSignature(hash);
        BigInteger r = signature[0];
        BigInteger s = signature[1].compareTo(HALF_N) > 0 ? CURVE.getN().subtract(signature[1]) : signature[1];
        BigInteger v = BigInteger.valueOf(chainId).shiftLeft(1)
                .add(BigInteger.valueOf(35L + recoveryId(hash, r, s)));

        byte[] raw = Rlp.list(Rlp.number(nonce), Rlp.number(gasPrice), Rlp.number(gasLimit), Rlp.bytes(target),
                Rlp.number(value), Rlp.bytes(data), Rlp.number(v), Rlp.number(r), Rlp.number(s));
        return new SignedTransaction("0x" + HexFormat.of().formatHex(raw), "0x" + HexFormat.of().formatHex(keccak(raw)));
    }

    private int recoveryId(byte[] hash, BigInteger r, BigInteger s) {
        BigInteger n = CURVE.getN();
        BigInteger e = new BigInteger(1, hash);
        BigInteger inverse = r.modInverse(n);
        for (int id = 0; id < 2; id++) {
            byte[] compressed = new byte[33];
            compressed[0] = (byte) (2 + id);
            byte[] x = Rlp.unsigned(r);
            System.arraycopy(x, 0, compressed, 33 - x.length, x.length);
            ECPoint candidate;
            try {
                candidate = CURVE.getCurve().decodePoint(compressed);
            } catch (IllegalArgumentException offCurve) {
                continue;
            }
            ECPoint recovered = candidate.multiply(s.multiply(inverse).mod(n))
                    .add(CURVE.getG().multiply(e.negate().multiply(inverse).mod(n))).normalize();
            if (recovered.equals(publicPoint)) return id;
        }
        throw new IllegalStateException("Cannot determine signature recovery id");
    }

    private static byte[] keccak(byte[] input) {
        return new Keccak.Digest256().digest(input);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("OPERATOR_PRIVATE_KEY must be a 0x-prefixed 32-byte secp256k1 key");
    }

    @Override
    public String toString() {
        return "OperatorKey[" + address + "]";
    }

    public record SignedTransaction(String raw, String hash) {}
}
