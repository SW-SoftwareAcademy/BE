package com.jogakbo.domain.web3.controller;

import com.jogakbo.domain.web3.dto.OrderResponses;
import com.jogakbo.domain.web3.dto.WalletResponses;
import com.jogakbo.domain.web3.dto.Web3Requests;
import com.jogakbo.domain.web3.service.BuyerWalletService;
import com.jogakbo.domain.web3.service.EscrowPaymentService;
import com.jogakbo.domain.web3.service.Web3InternalAccess;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 별도 컨테이너의 Web3 서버(방법 1)가 부르는 내부 API. 회원 토큰과 공유 비밀을 함께 요구한다.
 * 앱이 쓰는 주소가 아니며 프록시에서도 /internal/ 은 밖에 열지 않는다.
 */
@Hidden
@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/web3")
public class Web3InternalController {
    static final String SECRET = "X-Web3-Internal-Secret";

    private final Web3InternalAccess access;
    private final BuyerWalletService wallets;
    private final EscrowPaymentService payments;

    @PostMapping("/wallets")
    public BaseResponse<WalletResponses.Registered> wallet(@AuthenticationPrincipal Long memberId,
            @RequestHeader(value = SECRET, required = false) String secret, @RequestBody Web3Requests.WalletReport request) {
        access.require(secret);
        return BaseResponse.success(wallets.register(memberId, request));
    }

    @PostMapping("/orders/{participationId}")
    public BaseResponse<OrderResponses.Terms> order(@AuthenticationPrincipal Long memberId,
            @RequestHeader(value = SECRET, required = false) String secret, @PathVariable String participationId) {
        access.require(secret);
        return BaseResponse.success(payments.issueTerms(memberId, Web3Paths.participationId(participationId)));
    }
}
