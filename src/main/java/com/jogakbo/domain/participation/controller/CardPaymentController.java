package com.jogakbo.domain.participation.controller;

import com.jogakbo.domain.participation.dto.response.CardCheckout;
import com.jogakbo.domain.participation.service.CardCheckoutService;
import com.jogakbo.domain.participation.service.PortOneWebhookService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import static com.jogakbo.domain.participation.controller.BoardingController.positiveId;

@RestController
@RequiredArgsConstructor
@Tag(name = "CardPayment", description = "공동제작 카드 단건 결제")
public class CardPaymentController {
    private final CardCheckoutService checkout;
    private final PortOneWebhookService webhook;

    @Operation(summary = "뱃표 카드 결제 요청", description = """
            결제 기간 중 본인 CARD 뱃표의 확정 금액을 포트원에 등록합니다. 앱은 pgPayment로 엑심베이 카드 결제창을 호출합니다.
            pgPayment.paymentId는 포트원 주문 ID, 바깥 paymentId는 조각보 결제 완료 확인에 사용하는 ID입니다.
            """)
    @PostMapping("/api/v1/participations/{participationId}/payment")
    public BaseResponse<CardCheckout> start(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(schema = @Schema(type = "integer", format = "int64"), example = "27")
            @PathVariable String participationId) {
        return BaseResponse.success(checkout.start(memberId, positiveId("participationId", participationId)));
    }

    @Operation(summary = "카드 결제 완료 확인", description = """
            포트원에서 본인 뱃표의 결제를 조회해 금액과 결제 정보를 대조합니다. 완료 확인은 재호출할 수 있습니다.
            REVIEW_REQUIRED는 포트원에 승인 건이 있고 서버에서 자동 반영 여부를 확인 중인 경우입니다.
            """)
    @PostMapping("/api/v1/payments/{paymentId}/complete")
    public BaseResponse<CardCheckout.Result> complete(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(schema = @Schema(type = "integer", format = "int64"), example = "501") @PathVariable String paymentId) {
        return BaseResponse.success(checkout.complete(memberId, positiveId("paymentId", paymentId)));
    }

    @Operation(summary = "포트원 결제 알림 수신", description = "포트원 V2가 전송한 원문과 서명 헤더를 검증하고 카드 결제 결과를 동기화합니다.")
    @PostMapping(path = "/api/v1/payments/webhook/portone", consumes = "application/json")
    public void receiveWebhook(@RequestHeader(value = "webhook-id", required = false) String id,
                               @RequestHeader(value = "webhook-timestamp", required = false) String timestamp,
                               @RequestHeader(value = "webhook-signature", required = false) String signature,
                               @RequestBody byte[] body) {
        webhook.receive(id, timestamp, signature, body);
    }
}
