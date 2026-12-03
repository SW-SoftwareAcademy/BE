package com.jogakbo.domain.participation.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record TicketPaymentDetails(Long participationId, Integer boardingNumber, ProjectSummary project,
                                   String countryCode, int quantity, Long paymentId,
                                   ParticipationPayment.Status paymentStatus, LocalDateTime paymentDeadline,
                                   Amounts amounts, Method method, TicketDetails.Destination destination,
                                   Failure lastFailure, PgPayment pgPayment, LocalDateTime paidAt, CardCharge charge,
                                   DisplayAmounts displayAmounts,
                                   @Schema(description = "CARD 단건 결제의 화면 상태. USDC는 null. 완료 확인 결과와 같은 상태 체계")
                                   CardCheckout.State checkoutState,
                                   @Schema(description = "CARD 결제 요청을 다시 시작할 수 있는지. 서버 설정·PG 가용성은 POST에서 확인")
                                   boolean canPay,
                                   @Schema(description = "환불 진행. 내림·결제 미달 실패로 환불 대상이 된 결제만 값이 있습니다.", nullable = true)
                                   TicketRefund refund,
                                   @Schema(description = "USDC 안전결제의 작가 지갑 주소. 등록된 주문 값, 없으면 작가의 현재 Base Sepolia 지갑. 지갑이 없거나 CARD면 null", nullable = true)
                                   String artistWalletAddress,
                                   @Schema(description = "USDC 안전결제의 발송 기한(예상 발송일 23:59:59 KST 또는 등록된 주문 값). 정할 수 없거나 CARD면 null", nullable = true)
                                   java.time.OffsetDateTime shipDeadline) {
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
public record ProjectSummary(Long projectId, String title, String artistName,
                                 @io.swagger.v3.oas.annotations.media.Schema(description = "TAKEN_DOWN이면 결제창을 열 수 없습니다. 과거 결제 내역 조회는 유지합니다.")
                                 com.jogakbo.domain.project.entity.ProjectStatus status) {}
    public record Amounts(int unitPrice, int itemAmount, int bundleShippingFee, Integer shippingTierQuantity,
                          int domesticShippingFee, int dutiesAndTaxes, int totalAmount, java.math.BigDecimal totalAmountUsd,
                          String totalAmountUsdc, Long quotedTotalAmount) {}
    public record Method(PaymentMethodType type, Card card,
                         @Schema(description = "서버에 저장된 USDC 잔액. 연결한 Circle 지갑(BASE-SEPOLIA)은 null이며 GET /api/v1/web3/wallets/me/balance로 조회합니다.", nullable = true)
                         String usdcBalance) {}
    public record Card(Long cardId, String brand, String last4) {}
    public record Failure(LocalDateTime failedAt, String failureCode, String failureMessage, LocalDateTime nextRetryAt) {}
    public record PgPayment(String pgPaymentId, String orderName, int totalAmount, String currency,
                            @Schema(description = "포트원 SDK 결제창 언어. 회원 선택 국가 KR→KO_KR, JP→JA_JP, 그 외·미설정→EN_US",
                                    example = "JA_JP") CardCheckoutLocale locale) {}
}
