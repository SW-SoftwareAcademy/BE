package com.jogakbo.domain.web3.controller;

import com.jogakbo.domain.web3.dto.WalletResponses;
import com.jogakbo.domain.web3.dto.Web3Requests;
import com.jogakbo.domain.web3.service.BuyerWalletService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/web3/wallets")
@Tag(name = "Web3Wallet", description = "Circle 사용자 제어형 지갑 (Base Sepolia 테스트넷)")
public class Web3WalletController {
    private final BuyerWalletService service;

    @PostMapping("/session")
    @Operation(summary = "지갑 로그인(PIN 방식)", description = "회원마다 Circle 사용자(jogakbo-member-{회원ID})를 만들고 60분 userToken 과 encryptionKey 를 돌려줍니다. 서버는 값을 저장하지 않습니다.")
    public BaseResponse<WalletResponses.Session> session(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(service.session(memberId));
    }

    @PostMapping("/email-otp")
    @Operation(summary = "이메일 OTP 지갑 로그인 시작(선택)", description = "이메일은 로그인한 회원 이메일과 같아야 합니다(대소문자 무시). Circle 콘솔의 SMTP 설정이 필요합니다.")
    public BaseResponse<WalletResponses.EmailOtp> emailOtp(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
                                                           @RequestBody Web3Requests.EmailOtp request) {
        return BaseResponse.success(service.emailOtp(memberId, request));
    }

    @PostMapping
    @Operation(summary = "지갑 만들기", description = "지갑 생성 챌린지를 돌려줍니다. 이미 만든 사용자면 alreadyInitialized=true, challengeId=null 입니다.")
    public BaseResponse<WalletResponses.Creation> create(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestHeader(value = Web3Paths.CIRCLE_TOKEN, required = false) String userToken) {
        return BaseResponse.success(service.create(memberId, userToken));
    }

    @GetMapping("/me")
    @Operation(summary = "내 지갑", description = "처음 조회한 회원에게 지갑 주소를 묶습니다. 다른 회원의 지갑이면 403, 이 회원에 다른 지갑이 이미 있으면 409, 지갑이 없으면 404 입니다.")
    public BaseResponse<WalletResponses.Wallet> me(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestHeader(value = Web3Paths.CIRCLE_TOKEN, required = false) String userToken) {
        return BaseResponse.success(service.me(memberId, userToken));
    }

    @GetMapping("/me/balance")
    @Operation(summary = "USDC · 가스 ETH 잔액")
    public BaseResponse<WalletResponses.Balance> balance(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestHeader(value = Web3Paths.CIRCLE_TOKEN, required = false) String userToken) {
        return BaseResponse.success(service.balance(memberId, userToken));
    }

    @GetMapping("/me/transactions")
    @Operation(summary = "지갑 거래 내역", description = "Circle 의 최근 50건 안에서 page(0~1000) · size(0~50, 0은 20)로 나눕니다. 확인된 에스크로 이벤트와 맞는 거래만 DEPOSIT·REFUND·RELEASE·DISPUTE 로 표시하고, USDC 일반 이체는 TRANSFER 입니다.")
    public BaseResponse<WalletResponses.Transactions> transactions(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestHeader(value = Web3Paths.CIRCLE_TOKEN, required = false) String userToken,
            @RequestParam(required = false) String page, @RequestParam(required = false) String size) {
        return BaseResponse.success(service.transactions(memberId, userToken, page, size));
    }
}
