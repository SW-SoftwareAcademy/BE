package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.participation.entity.PaymentRefund;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = """
        결제 한 건의 환불 진행. 환불 대상이 아니면 null.
        PENDING 카드 자동 환불 진행 중, ACTION_REQUIRED 운영팀 확인 중, ACCOUNT_REQUESTED 환불 계좌 입력 필요,
        ACCOUNT_SUBMITTED 계좌 제출 완료·이체 대기, COMPLETED 환불 완료, INTEGRATION_PENDING USDC 환불 연동 대기""")
public record TicketRefund(
        Long refundId,
        PaymentRefund.Status status,
        @Schema(description = "TAKEDOWN 공동제작 내림, PAYMENT_INCOMPLETE 결제 미달 실패, ESCROW_REFUND 체인 환불") PaymentRefund.Reason reason,
        @Schema(description = "환불 금액(원). 결제 합계 전액") int amount,
        @Schema(description="회원 표시 통화로 환산한 환불 참고 금액. 실제 카드 취소/체인 통화는 바꾸지 않습니다")
        com.jogakbo.global.common.PriceDisplay displayAmount,
        @Schema(description = "CARD_CANCEL 카드 취소, BANK_TRANSFER 계좌이체, USDC_ESCROW 체인 환불. 완료 전 null", nullable = true) PaymentRefund.CompletionMethod completionMethod,
        @Schema(description = "팬이 지금 환불 계좌를 입력·수정할 수 있는지") boolean accountInputAvailable,
        LocalDateTime accountRequestedAt,
        @Schema(description = "제출한 계좌(끝 4자리만). 미제출이면 null", nullable = true) Account account,
        LocalDateTime completedAt,
        @Schema(description = "계좌 제출 시 expectedVersion") long version) {

    public record Account(String bankName, @Schema(example = "****4567") String accountMasked, String holderName,
                          LocalDateTime submittedAt) {}

    public static TicketRefund from(PaymentRefund refund) {
        return from(refund, null);
    }

    public static TicketRefund from(PaymentRefund refund, com.jogakbo.global.common.ExchangeRates.DisplayQuote quote) {
        if (refund == null) return null;
        var status = refund.status();
        return new TicketRefund(refund.getId(), status, PaymentRefund.Reason.valueOf(refund.getReason()), refund.getAmountKrw(),
                quote == null ? null : quote.price(refund.getAmountKrw()),
                refund.getCompletionMethod() == null ? null : PaymentRefund.CompletionMethod.valueOf(refund.getCompletionMethod()),
                status == PaymentRefund.Status.ACCOUNT_REQUESTED || status == PaymentRefund.Status.ACCOUNT_SUBMITTED,
                refund.getAccountRequestedAt(),
                refund.getAccountLast4() == null ? null : new Account(refund.getBankName(), refund.accountMasked(), refund.getHolderName(),
                        refund.getAccountSubmittedAt()),
                refund.getCompletedAt(), refund.getVersion());
    }
}
