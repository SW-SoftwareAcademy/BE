package com.jogakbo.domain.web3.chain;

import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.exception.Web3Exception;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 운영 지갑(ORDER_MANAGER · SHIPPING · ARBITER 역할) 거래 전송. Base Sepolia 의 에스크로 계약만 호출하고 값(ETH)은 보내지 않는다.
 * 누구나 부를 수 있는 자동 구매확정은 역할이 없는 가스 전용 키(WEB3_AUTO_CONFIRM_PRIVATE_KEY)를 따로 둘 수 있다.
 * nonce가 겹치지 않도록 한 번에 하나씩 보낸다. 서버를 여러 대로 늘리면 별도의 분산 잠금이 필요하다.
 */
@Component
public class OperatorWallet {
    private static final BigInteger MAX_GAS = BigInteger.valueOf(1_000_000);
    /** 비정상 RPC 응답으로 운영 지갑의 가스비가 소진되지 않게 하는 상한(50 gwei). */
    private static final BigInteger MAX_GAS_PRICE = BigInteger.valueOf(50_000_000_000L);

    private final EscrowRpc rpc;
    private final Web3Settings settings;
    private final OperatorKey key;
    private final OperatorKey autoConfirmKey;
    private final Duration receiptTimeout;
    private final Duration receiptPoll;
    private final ReentrantLock lock = new ReentrantLock(true);

    public OperatorWallet(EscrowRpc rpc, Web3Settings settings,
                          @Value("${OPERATOR_PRIVATE_KEY:}") String privateKey,
                          @Value("${WEB3_AUTO_CONFIRM_PRIVATE_KEY:}") String autoConfirmPrivateKey,
                          @Value("${WEB3_RECEIPT_TIMEOUT_MS:30000}") long receiptTimeoutMs,
                          @Value("${WEB3_RECEIPT_POLL_MS:1000}") long receiptPollMs) {
        this.rpc = rpc;
        this.settings = settings;
        this.key = privateKey.isBlank() ? null : OperatorKey.parse(privateKey.strip());
        this.autoConfirmKey = autoConfirmPrivateKey.isBlank() ? this.key : parseAutoConfirmKey(autoConfirmPrivateKey.strip());
        this.receiptTimeout = Duration.ofMillis(receiptTimeoutMs);
        this.receiptPoll = Duration.ofMillis(Math.max(1, receiptPollMs));
    }

    public void requireConfigured() {
        require(key);
    }

    private void require(OperatorKey signer) {
        if (!settings.enabled() || signer == null) {
            throw new Web3Exception(Web3ErrorCode.UNAVAILABLE, "안전결제 운영 지갑이 아직 설정되지 않았어요.");
        }
    }

    private static OperatorKey parseAutoConfirmKey(String value) {
        try {
            return OperatorKey.parse(value);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("WEB3_AUTO_CONFIRM_PRIVATE_KEY must be a 0x-prefixed 32-byte secp256k1 key");
        }
    }

    /** 체인 주문 재확인과 전송을 같은 구간에서 처리한다. */
    public <T> T exclusively(Supplier<T> action) {
        requireConfigured();
        return locked(action);
    }

    /** 자동 구매확정 실행 구간. 두 키가 같아도 nonce 가 겹치지 않게 같은 잠금을 쓴다. */
    public <T> T exclusivelyForAutoConfirm(Supplier<T> action) {
        require(autoConfirmKey);
        return locked(action);
    }

    private <T> T locked(Supplier<T> action) {
        try {
            if (!lock.tryLock(45, TimeUnit.SECONDS)) throw new Web3Exception(Web3ErrorCode.DUPLICATE);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new Web3Exception(Web3ErrorCode.UNAVAILABLE);
        }
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }

    /**
     * 시뮬레이션(estimateGas) → 서명 → 전송 → 확정(2블록) 대기. {@code submitting}은 전송 직전에 해시를 받아
     * 응답을 잃어도 같은 거래를 추적할 수 있게 저장한다.
     */
    public String send(byte[] input, Consumer<String> submitting) {
        return send(key, input, submitting);
    }

    /** 자동 구매확정(releaseAfterConfirmWindow)만 가스 전용 키로 보낸다. */
    public String sendAutoConfirm(String orderId, Consumer<String> submitting) {
        return send(autoConfirmKey, EscrowCalls.releaseAfterConfirmWindow(orderId), submitting);
    }

    private String send(OperatorKey signer, byte[] input, Consumer<String> submitting) {
        if (!lock.isHeldByCurrentThread()) throw new IllegalStateException("exclusively 안에서만 보낼 수 있습니다.");
        rpc.confirmedHead(); // 체인 ID(84532)와 계약의 USDC 주소 확인
        BigInteger price = rpc.gasPrice().multiply(BigInteger.valueOf(12)).divide(BigInteger.TEN).max(BigInteger.ONE);
        BigInteger gas = rpc.estimateGas(signer.address(), input).multiply(BigInteger.valueOf(13)).divide(BigInteger.TEN);
        if (price.compareTo(MAX_GAS_PRICE) > 0 || gas.signum() <= 0 || gas.compareTo(MAX_GAS) > 0) {
            throw new Web3Exception(Web3ErrorCode.UNAVAILABLE);
        }
        var transaction = signer.sign(Web3Settings.CHAIN_ID, rpc.pendingNonce(signer.address()), price, gas,
                settings.escrow(), BigInteger.ZERO, input);
        submitting.accept(transaction.hash());
        rpc.sendRawTransaction(transaction.raw(), transaction.hash());
        await(transaction.hash());
        return transaction.hash();
    }

    private void await(String hash) {
        long end = System.nanoTime() + receiptTimeout.toNanos();
        while (true) {
            var receipt = rpc.receipt(hash);
            if (receipt.isPresent()) {
                if (!receipt.get().success()) {
                    throw new Web3Exception(Web3ErrorCode.CONFLICT, "체인에서 거래가 거절됐어요.");
                }
                if (rpc.latestBlockNumber() > receipt.get().blockNumber()) return;
            }
            if (System.nanoTime() > end) {
                throw new Web3Exception(Web3ErrorCode.UNAVAILABLE, "거래를 보냈지만 아직 확정되지 않았어요. 잠시 후 다시 확인해 주세요.");
            }
            try {
                Thread.sleep(receiptPoll.toMillis());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new Web3Exception(Web3ErrorCode.UNAVAILABLE);
            }
        }
    }
}
