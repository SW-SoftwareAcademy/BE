package com.jogakbo.domain.web3.controller;

import com.jogakbo.domain.web3.dto.OrderResponses;
import com.jogakbo.domain.web3.service.EscrowBuyerActionService;
import com.jogakbo.domain.web3.service.EscrowPaymentService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/web3/orders/{participationId}")
@Tag(name = "Web3Escrow", description = "Base Sepolia 테스트 USDC 안전결제")
public class EscrowActionController {
    private final EscrowPaymentService payments;
    private final EscrowBuyerActionService actions;

    @PostMapping("/payment-request")
    @Operation(summary = "안전결제 결제 요청", description = "조각보 DB 의 금액 · 구매자 지갑 · 작가 지갑 · 발송 기한(예상 발송일 23:59:59 KST)으로 체인 주문을 등록하고 approve · deposit 챌린지를 만듭니다. 결제 완료는 Deposited 이벤트 확인 뒤에 반영합니다.")
    public BaseResponse<OrderResponses.PaymentRequest> paymentRequest(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId, @PathVariable String participationId,
            @RequestHeader(value = Web3Paths.CIRCLE_TOKEN, required = false) String userToken,
            @RequestHeader(value = Web3Paths.IDEMPOTENCY_KEY, required = false) String key) {
        return BaseResponse.success(payments.request(memberId, Web3Paths.participationId(participationId), userToken, key));
    }

    @PostMapping("/refund-request")
    @Operation(summary = "환불 청구 챌린지", description = "예치됨(FUNDED) 상태에서 발송 기한이 지난 주문만 가능합니다.")
    public BaseResponse<OrderResponses.Challenge> refundRequest(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId, @PathVariable String participationId,
            @RequestHeader(value = Web3Paths.CIRCLE_TOKEN, required = false) String userToken,
            @RequestHeader(value = Web3Paths.IDEMPOTENCY_KEY, required = false) String key) {
        return BaseResponse.success(actions.refund(memberId, Web3Paths.participationId(participationId), userToken, key));
    }

    @PostMapping("/receipt-confirmation")
    @Operation(summary = "구매확정 챌린지", description = "집화 확인(SHIPPED) 상태에서만 가능합니다.")
    public BaseResponse<OrderResponses.Challenge> receiptConfirmation(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId, @PathVariable String participationId,
            @RequestHeader(value = Web3Paths.CIRCLE_TOKEN, required = false) String userToken,
            @RequestHeader(value = Web3Paths.IDEMPOTENCY_KEY, required = false) String key) {
        return BaseResponse.success(actions.confirmReceipt(memberId, Web3Paths.participationId(participationId), userToken, key));
    }

    @PostMapping("/disputes")
    @Operation(summary = "분쟁 열기 챌린지(multipart)", description = "SHIPPED 상태에서만 가능합니다. description 필수(1000자 이하), photos 0~5장 · 장당 10MB · jpeg/png/webp/heic. 증빙은 체인에 올리지 않고 비공개로 저장합니다.")
    public BaseResponse<OrderResponses.Dispute> dispute(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId, @PathVariable String participationId,
            @RequestHeader(value = Web3Paths.CIRCLE_TOKEN, required = false) String userToken,
            @RequestHeader(value = Web3Paths.IDEMPOTENCY_KEY, required = false) String key,
            @RequestParam(required = false) String description,
            @RequestPart(required = false) List<MultipartFile> photos) {
        return BaseResponse.success(actions.dispute(memberId, Web3Paths.participationId(participationId), userToken, key,
                description, photos));
    }
}
