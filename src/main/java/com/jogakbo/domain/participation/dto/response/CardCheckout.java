package com.jogakbo.domain.participation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record CardCheckout(
        @Schema(description = "조각보 내부 결제 ID. 결제 완료 확인 API에 사용합니다.", example = "501") long paymentId,
        LocalDateTime paymentDeadline,
        PgPayment pgPayment
) {
    public record PgPayment(
            @Schema(example = "store-your-portone-store-id") String storeId,
            @Schema(example = "channel-key-your-eximbay-test-channel") String channelKey,
            @Schema(description = "포트원 결제 요청의 paymentId", example = "jogakbocard73b209eb9ef34b1f9ed8fdb7191c67e1")
            String paymentId,
            @Schema(example = "달토끼 아크릴 키링") String orderName,
            @Schema(description = "주문에 저장한 청구 금액. USD는 센트, 기존 KRW 주문은 원입니다.", example = "2428") int totalAmount,
            @Schema(description = "실제 청구 통화", example = "USD", allowableValues = {"USD", "KRW"}) String currency,
            @Schema(description = "포트원 SDK에 그대로 전달할 엑심베이 결제창 언어. 회원의 현재 선택 국가 KR→KO_KR, JP→JA_JP, 그 외·미설정→EN_US. 배송 국가·통화와 별개입니다.",
                    example = "JA_JP") CardCheckoutLocale locale
    ) {}

    public record Result(long paymentId, long participationId, State paymentStatus, LocalDateTime paidAt) {}

    public enum State { WAITING, FAILED, PAID, EXPIRED, REFUNDED, CANCELLED, REVIEW_REQUIRED }
}
