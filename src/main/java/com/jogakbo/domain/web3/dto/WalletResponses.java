package com.jogakbo.domain.web3.dto;

import com.jogakbo.global.common.PageInfo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public final class WalletResponses {
    private WalletResponses() {}

    @Schema(name = "Web3WalletSession")
    public record Session(String userToken, String encryptionKey) {}

    @Schema(name = "Web3RegisteredWallet")
    public record Registered(String address, String blockchain) {}

    @Schema(name = "Web3WalletEmailOtp")
    public record EmailOtp(String deviceToken, String deviceEncryptionKey, String otpToken) {}

    @Schema(name = "Web3WalletCreation")
    public record Creation(@Schema(nullable = true) String challengeId, boolean alreadyInitialized) {}

    @Schema(name = "Web3Wallet")
    public record Wallet(String walletId, String address, String blockchain, String accountType) {}

    @Schema(name = "Web3WalletBalance")
    public record Balance(String token, int decimals,
                          @Schema(description = "에스크로 USDC 잔액. 최소 단위 정수 문자열(소수 6자리)") String amount,
                          @Schema(description = "가스비용 테스트 ETH 잔액(wei 문자열)") String gasAmount) {}

    @Schema(name = "Web3WalletTransaction")
    public record Transaction(@Schema(nullable = true) String txHash,
                              @Schema(allowableValues = {"DEPOSIT", "REFUND", "RELEASE", "DISPUTE", "TRANSFER"}) String kind,
                              @Schema(allowableValues = {"IN", "OUT", "NONE"}) String direction,
                              @Schema(nullable = true) String orderId,
                              @Schema(nullable = true) Long participationId,
                              String amount,
                              @Schema(allowableValues = {"PENDING", "CONFIRMED", "FAILED"}) String status,
                              @Schema(nullable = true) String createdAt,
                              @Schema(nullable = true) String explorerUrl) {}

    @Schema(name = "Web3WalletTransactions")
    public record Transactions(List<Transaction> content, PageInfo pageInfo) {}
}
