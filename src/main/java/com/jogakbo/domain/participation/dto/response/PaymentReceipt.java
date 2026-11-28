package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record PaymentReceipt(
        @Schema(description = "조각보 내부 결제 ID", example = "501") long paymentId,
        @Schema(description = "승인 완료 또는 전액 환불", allowableValues = {"PAID", "REFUNDED"}, example = "PAID")
        ParticipationPayment.Status paymentStatus,
        @Schema(description = "뱃표 ID", example = "27") long participationId,
        Project project,
        @Schema(description = "뱃표에 저장된 배송 국가 코드", example = "US") String countryCode,
        @Schema(description = "결제한 굿즈 수량", example = "1") int quantity,
        Amounts amounts,
        CardCharge charge,
        Method method,
        @Schema(description = "최초 결제 승인 시각", example = "2026-11-22T14:30:00") LocalDateTime paidAt,
        @Schema(description = "포트원이 제공한 카드 승인번호. 조회할 수 없으면 null", example = "30218841", nullable = true)
        String approvalNumber
) {
    @Schema(name = "PaymentReceiptProject")
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
public record Project(
            @Schema(description = "공동제작 ID", example = "15") long projectId,
            @Schema(description = "공동제작 제목", example = "조각보 키링 공동제작") String title
    ) {}

    @Schema(name = "PaymentReceiptAmounts", description = "결제 시 저장한 원화 금액과 배송비 적용 구간")
    public record Amounts(
            @Schema(description = "굿즈 한 개의 금액", example = "10500") int unitPrice,
            @Schema(description = "굿즈 금액 합계", example = "10500") int itemAmount,
            @Schema(description = "묶음 배송비", example = "1000") int bundleShippingFee,
            @Schema(description = "묶음 배송비 산정에 적용된 수량 구간", example = "1", nullable = true) Integer shippingTierQuantity,
            @Schema(description = "현지 배송비", example = "0") int domesticShippingFee,
            @Schema(description = "관세 및 세금", example = "0") int dutiesAndTaxes,
            @Schema(description = "상품·배송·세금의 원화 기준 합계", example = "11500") int totalAmount,
            @Schema(description = "달러 환산 총액. 환율 기준 확정 전에는 null", nullable = true) Integer totalAmountUsd
    ) {}

    @Schema(name = "PaymentReceiptMethod")
    public record Method(
            @Schema(description = "결제 수단", allowableValues = "CARD", example = "CARD") PaymentMethodType type,
            @Schema(description = "포트원이 제공한 카드 브랜드", example = "VISA", nullable = true) String brand,
            @Schema(description = "포트원이 공개한 카드번호 끝 네 자리", example = "4821", nullable = true) String last4
    ) {}
}
