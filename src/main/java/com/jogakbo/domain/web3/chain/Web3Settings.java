package com.jogakbo.domain.web3.chain;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.URI;

@Component
public record Web3Settings(
        @Value("${WEB3_SYNC_ENABLED:false}") boolean enabled,
        @Value("${WEB3_RPC_URL:}") String rpcUrl,
        @Value("${WEB3_ESCROW_ADDRESS:0x82D2cef40268616DF9afFbDc9424B61a10e3678d}") String escrow,
        @Value("${WEB3_USDC_ADDRESS:0x036CbD53842c5426634e7929541eC2318f3dCF7e}") String usdc,
        @Value("${WEB3_START_BLOCK:0}") long startBlock,
        @Value("${WEB3_BOARDING_PASS_ADDRESS:}") String boardingPass) {
    public static final long CHAIN_ID = 84532;
    public static final int CONFIRMATIONS = 2;
    public Web3Settings {
        escrow = EscrowAbi.address(escrow);
        usdc = EscrowAbi.address(usdc);
        // 비우면 에스크로 계약의 boardingPass() 로 읽는다.
        boardingPass = boardingPass.isBlank() ? "" : EscrowAbi.address(boardingPass.strip());
        if (startBlock < 0) throw new IllegalArgumentException("WEB3_START_BLOCK must be non-negative");
        if (enabled && startBlock == 0) throw new IllegalArgumentException("Set WEB3_START_BLOCK to the deployment block before enabling sync");
        if (enabled || !rpcUrl.isBlank()) {
            URI uri = URI.create(rpcUrl);
            boolean loopback = uri.getHost()!=null && java.util.Set.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost());
            if (uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null
                    || !("https".equals(uri.getScheme()) || (loopback && "http".equals(uri.getScheme()))))
                throw new IllegalArgumentException("WEB3_RPC_URL must use HTTPS (HTTP only for loopback tests)");
        }
    }
}
