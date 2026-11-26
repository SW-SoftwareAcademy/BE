package com.jogakbo.domain.participation.controller;

import com.jogakbo.domain.participation.dto.request.RefundRequests;
import com.jogakbo.domain.participation.service.PaymentRefundOperationService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.participation.dto.response.AdminPaymentResponses;

@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/admin/payments")
@Tag(name = "AdminPayment", description = "결제·환불 운영 조회")
public class AdminPaymentRefundController {
    private final ObjectMapper json;
    private final PaymentRefundOperationService service;

    @PostMapping("/{paymentId}/refund-account-requests")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "환불 계좌 입력 요청 보내기", description = """
            B19 · Figma G2a. 자동 카드 환불이 3회 실패했거나 카드로 환불할 수 없는 건(refund.status=ACTION_REQUIRED),
            USDC 대체 환불을 기다리는 건(INTEGRATION_PENDING)에 팬 앱 알림(REFUND_NOTICE)으로 계좌 입력을 요청합니다.
            성공하면 ACCOUNT_REQUESTED가 됩니다. Idempotency-Key 필수, expectedVersion은 결제 상세 refund.version.""")
    public BaseResponse<AdminPaymentResponses.AccountRequested> requestAccount(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
                                                            @PathVariable @Positive Long paymentId,
                                                            @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                            @Valid @RequestBody RefundRequests.AccountRequest input) {
        return BaseResponse.success(json.convertValue(service.requestAccount(adminId, paymentId, key, input), AdminPaymentResponses.AccountRequested.class));
    }

    @PostMapping("/{paymentId}/bank-refund-confirmation")
    @Operation(summary = "계좌이체 환불 완료 기록", description = """
            팬이 계좌를 제출한 건(refund.status=ACCOUNT_SUBMITTED)에 실제 이체를 마친 뒤 기록합니다.
            결제는 REFUNDED, 환불은 COMPLETED(BANK_TRANSFER)가 되고 팬에게 알림을 보냅니다.
            서버는 이체를 실행하지 않습니다. Idempotency-Key 필수.""")
    public BaseResponse<AdminPaymentResponses.BankRefundConfirmed> confirmBankRefund(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
                                                               @PathVariable @Positive Long paymentId,
                                                               @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                               @Valid @RequestBody RefundRequests.BankRefund input) {
        return BaseResponse.success(json.convertValue(service.confirmBankRefund(adminId, paymentId, key, input), AdminPaymentResponses.BankRefundConfirmed.class));
    }
}
