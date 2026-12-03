package com.jogakbo.domain.participation.controller;

import com.jogakbo.domain.participation.dto.response.CardCheckout;
import com.jogakbo.domain.participation.dto.response.PaymentReceipt;
import com.jogakbo.domain.participation.service.CardCheckoutService;
import com.jogakbo.domain.participation.service.PortOneWebhookService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import static com.jogakbo.domain.participation.controller.BoardingController.positiveId;

@RestController
@RequiredArgsConstructor
@Tag(name = "CardPayment", description = """
        공동제작 굿즈 카드 단건 결제입니다.
        본인 뱃표 결제 정보 조회 → 결제 요청 → 포트원 결제창 → 서버에 완료 확인 순서로 연동합니다.
        Swagger의 Authorize에 팬 로그인 응답의 accessToken을 넣은 다음 결제 요청과 완료 확인을 실행하세요.
        """)
public class CardPaymentController {
    private final CardCheckoutService checkout;
    private final PortOneWebhookService webhook;

    @Operation(summary = "1. 뱃표 카드 결제창 열기 준비", description = """
            엑심베이 SDK 호출 직전에 구매자 성명을 입력받아 customer.fullName과 customer.email을 전달해야 합니다. 활동명을 실명으로 대체하지 않습니다. 서버 회원 실명 저장은 하지 않습니다.
            ‘지금 결제하기’를 눌렀을 때 호출합니다. 모집 마감 후 결제가 열린 본인의 `CARD` 뱃표가 필요합니다.

            - **경로**에 탑승 응답 또는 `GET /api/v1/participations/me`에서 받은 `participationId`를 넣으세요.
              예시 `POST /api/v1/participations/27/payment`. 요청 본문은 비웁니다.
            - **포트원 결제 정보 사전 등록**은 조각보 서버가 `POST https://api.portone.io/payments/{paymentId}/pre-register`로 호출합니다.
              여기서 `paymentId`는 포트원 주문 ID(`data.pgPayment.paymentId`)입니다.
              [포트원 V2 REST API 공식 문서](https://developers.portone.io/api/rest-v2/payment?v=v2)에서 ‘결제 정보 사전 등록’을 확인하세요.
            - **결제창**은 앱에서 엑심베이 V2 SDK로 엽니다. 응답 `data.pgPayment`의 `storeId`, `channelKey`, `paymentId`,
              `orderName`, `totalAmount`, `currency`, `locale`을 SDK에 전달하세요. 결제창을 열기 전에 실제 청구액을 표시하세요.
              `locale`은 회원이 선택한 국가 기준으로 KR은 KO_KR(한국어), JP는 JA_JP(일본어), 그 외·미설정은 EN_US(영어)입니다.
              배송지·카드 발급 국가를 언어 지정 용도로 전달하지 않습니다. PG 사전 등록이 아닌 앱의 SDK 요청에 넣어야 적용됩니다.
              예를 들어 `USD`의 `2428`은 US$24.28입니다. 기존 `KRW` 주문의 단위는 원입니다.
              구매자 이름·이메일과 모바일 복귀 설정도 SDK에 전달합니다.
              카드 번호와 CVC는 결제창에서 입력합니다. Swagger로 이 API를 호출하면 결제창에 필요한 값까지 확인할 수 있습니다.
            - **완료 확인 ID**로 `data.paymentId`를 보관하세요. SDK에는 `data.pgPayment.paymentId`를 사용합니다.
            - 실패 후 결제 기간 내에 다시 호출하면 같은 포트원 주문 ID를 반환합니다.
            - 신규 주문의 상점·채널·주문명과 실제 청구 USD를 저장합니다. 재시도는 저장값을 유지하며
              설정 채널이 달라지면 PAYMENT503_01로 차단합니다. 기존 주문은 기존 통화·금액을 유지합니다.
            """)
    @ApiResponse(responseCode = "200", description = "포트원 주문 사전 등록 성공. 앱에서 결제창을 열 수 있음", useReturnTypeSchema = true,
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/BaseResponseCardCheckout"), examples = @ExampleObject(name = "결제창 요청 값", value = """
                    {
                      "success": true, "code": "SUCCESS", "message": "요청이 성공적으로 처리되었습니다.",
                      "data": {
                        "paymentId": 501, "paymentDeadline": "2026-11-22T18:00:00",
                        "pgPayment": {
                          "storeId": "store-your-portone-store-id", "channelKey": "channel-key-your-eximbay-test-channel",
                          "paymentId": "jogakbocard73b209eb9ef34b1f9ed8fdb7191c67e1",
                          "orderName": "달토끼 아크릴 키링", "totalAmount": 2428, "currency": "USD", "locale": "JA_JP"
                        }
                      }
                    }
                    """)))
    @ApiResponse(responseCode = "400", description = "뱃표 ID가 양의 정수가 아님", content = @Content)
    @ApiResponse(responseCode = "401", description = "회원 로그인 토큰 필요", content = @Content)
    @ApiResponse(responseCode = "403", description = "활성 USER(FAN·ARTIST) 계정 필요", content = @Content)
    @ApiResponse(responseCode = "404", description = "본인 뱃표 또는 결제 정보를 찾을 수 없음", content = @Content)
    @ApiResponse(responseCode = "409", description = "PAYMENT409_06 · CARD 이외의 뱃표, 결제 기한 만료, 이미 승인 또는 취소 확인 중", content = @Content)
    @ApiResponse(responseCode = "503", description = "PAYMENT503_01 · 포트원 설정 또는 요청 실패 / PAYMENT503_02 · USD 청구액 확정 실패", content = @Content)
    @PostMapping("/api/v1/participations/{participationId}/payment")
    public BaseResponse<CardCheckout> start(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "탑승 응답 또는 내 뱃표 목록의 participationId", schema = @Schema(type = "integer", format = "int64", minimum = "1"), example = "27")
            @PathVariable String participationId) {
        return BaseResponse.success(checkout.start(memberId, positiveId("participationId", participationId)));
    }

    @Operation(summary = "2. 카드 결제 완료 확인", description = """
            엑심베이 결제창이 닫힌 후 호출합니다. 서버가 포트원에서 결제 상태·금액·통화·채널·승인 시각을 다시 조회합니다.
            서버에 이미 승인이나 환불이 확정돼 있으면 저장된 결과를 반환합니다.

            - **경로**에 결제 요청 응답의 바깥쪽 `data.paymentId`를 넣으세요. 예시 `POST /api/v1/payments/501/complete`.
              요청 본문은 비웁니다. 같은 ID로 다시 확인할 수 있습니다.
            - `PAID`이면 결제 완료를 표시하세요. `WAITING`이면 승인 확인 전이므로 잠시 뒤 다시 확인하세요.
            - `FAILED`이면 결제 기한 내에 다시 결제를 요청할 수 있습니다. `EXPIRED`는 결제 기한 종료입니다.
            - `REVIEW_REQUIRED`는 승인 검증 또는 취소 결과를 확인 중인 상태입니다.
              `CANCELLED`는 검증에서 제외한 카드 승인이 취소된 상태이고, `REFUNDED`는 전액 취소를 확인한 상태입니다.
            """)
    @ApiResponse(responseCode = "200", description = "결제 상태 조회 성공. data.paymentStatus로 화면을 분기", useReturnTypeSchema = true,
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/BaseResponseCardCheckoutResult"), examples = {
                    @ExampleObject(name = "PAID", summary = "승인 완료", value = """
                            {"success": true, "code": "SUCCESS", "message": "요청이 성공적으로 처리되었습니다.",
                             "data": {"paymentId": 501, "participationId": 27, "paymentStatus": "PAID", "paidAt": "2026-11-22T14:30:00"}}
                            """),
                    @ExampleObject(name = "WAITING", summary = "승인 확인 대기", value = """
                            {"success": true, "code": "SUCCESS", "message": "요청이 성공적으로 처리되었습니다.",
                             "data": {"paymentId": 501, "participationId": 27, "paymentStatus": "WAITING", "paidAt": null}}
                            """)
            }))
    @ApiResponse(responseCode = "400", description = "결제 ID가 양의 정수가 아님", content = @Content)
    @ApiResponse(responseCode = "401", description = "회원 로그인 토큰 필요", content = @Content)
    @ApiResponse(responseCode = "403", description = "활성 USER(FAN·ARTIST) 계정 필요", content = @Content)
    @ApiResponse(responseCode = "404", description = "본인 뱃표의 포트원 카드 결제를 찾을 수 없음", content = @Content)
    @ApiResponse(responseCode = "503", description = "PAYMENT503_01 · 포트원 설정이 비어 있거나 포트원 요청 실패", content = @Content)
    @PostMapping("/api/v1/payments/{paymentId}/complete")
    public BaseResponse<CardCheckout.Result> complete(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "결제 요청 응답 data.paymentId에 있는 조각보 내부 결제 ID",
                    schema = @Schema(type = "integer", format = "int64", minimum = "1"), example = "501") @PathVariable String paymentId) {
        return BaseResponse.success(checkout.complete(memberId, positiveId("paymentId", paymentId)));
    }

    @Operation(summary = "카드 결제 영수증 조회", description = """
            로그인한 팬의 승인 완료(PAID) 또는 전액 환불(REFUNDED) 카드 결제만 조회합니다.
            amounts에는 상품·배송·세금의 원화 기준 내역을, charge에는 저장된 실제 카드 청구 통화와 금액을 반환합니다.
            실제 청구 금액의 단위는 USD 센트 또는 기존 KRW 원입니다. 전액 환불된 경우 charge에 같은 통화의 환불액을 반환합니다.
            카드 브랜드, 끝 네 자리, 승인번호는 포트원에서 확인할 수 없으면 null입니다.
            """)
    @ApiResponse(responseCode = "200", description = "카드 결제 영수증 조회 성공", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "결제 ID가 양의 정수가 아님", content = @Content)
    @ApiResponse(responseCode = "401", description = "회원 로그인 토큰 필요", content = @Content)
    @ApiResponse(responseCode = "403", description = "활성 USER(FAN·ARTIST) 계정 필요", content = @Content)
    @ApiResponse(responseCode = "404", description = "PAYMENT404_02 · 조회 가능한 본인 카드 결제를 찾을 수 없음", content = @Content)
    @GetMapping("/api/v1/payments/{paymentId}/receipt")
    public BaseResponse<PaymentReceipt> receipt(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "내 뱃표 상세의 payment.paymentId 또는 카드 결제 요청 응답의 data.paymentId",
                    schema = @Schema(type = "integer", format = "int64", minimum = "1"), example = "501") @PathVariable String paymentId) {
        return BaseResponse.success(checkout.receipt(memberId, positiveId("paymentId", paymentId)));
    }

    @Operation(summary = "포트원 V2 전용 · 결제 웹훅", description = """
            포트원 서버가 호출합니다. 테스트하려면 포트원 콘솔의 V2 테스트 웹훅에서 공개 HTTPS 수신 주소를 설정하고
            ‘호출 테스트’를 사용하세요. 아래 JSON은 본문 구조 예시입니다. 포트원이 생성한 서명은 전송한 본문 원문과 일치해야 합니다.

            처리하는 이벤트는 `Transaction.Paid`, `Transaction.Failed`, `Transaction.Cancelled`입니다.
            이미 승인한 주문의 전액 취소는 포트원에서 확인한 뒤 환불로 반영합니다.
            `data.paymentId`는 `data.pgPayment.paymentId`와 같은 포트원 주문 ID입니다.
            이벤트 도착 순서보다 서버 조회의 최신 상태를 우선합니다. 전액 취소가 승인보다 먼저 도착해도
            원승인 시각·저장 금액·통화·상점·채널을 확인하면 환불 영수증을 보존하며 좌석을 새로 배정하지 않습니다.
            부분 취소는 전액 환불로 표시하지 않습니다. 운영 환불 요청과 자동환불 정책은 이 API 범위 밖입니다.
            """)
    @ApiResponse(responseCode = "200", description = "알림 수신 성공. 응답 본문 비어 있음", content = @Content)
    @ApiResponse(responseCode = "400", description = "잘못된 JSON 본문", content = @Content)
    @ApiResponse(responseCode = "401", description = "PAYMENT401_01 · 필수 서명 헤더 누락, 서명 불일치 또는 타임스탬프 만료", content = @Content)
    @ApiResponse(responseCode = "503", description = "PAYMENT503_01 · 포트원 설정이 비어 있거나 포트원 요청 실패", content = @Content)
    @PostMapping(path = "/api/v1/payments/webhook/portone", consumes = "application/json")
    public void receiveWebhook(@Parameter(description = "포트원이 생성한 웹훅 메시지 ID", required = true)
                               @RequestHeader(value = "webhook-id", required = false) String id,
                               @Parameter(description = "포트원이 서명한 발송 시각. Unix timestamp 초 단위", required = true)
                               @RequestHeader(value = "webhook-timestamp", required = false) String timestamp,
                               @Parameter(description = "포트원이 생성한 v1 서명 헤더", required = true)
                               @RequestHeader(value = "webhook-signature", required = false) String signature,
                               @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                                       description = "포트원에서 서명한 원본 JSON 본문",
                                       content = @Content(mediaType = "application/json",
                                               schema = @Schema(implementation = PortOneWebhookEvent.class),
                                               examples = @ExampleObject(name = "Transaction.Paid", value = """
                                                       {"type": "Transaction.Paid", "timestamp": "2026-11-22T05:30:00Z",
                                                        "data": {"storeId": "store-your-portone-store-id",
                                                                 "paymentId": "jogakbocard73b209eb9ef34b1f9ed8fdb7191c67e1"}}
                                                       """)))
                               @RequestBody byte[] body) {
        webhook.receive(id, timestamp, signature, body);
    }

    @Schema(name = "PortOneWebhookEvent")
    private record PortOneWebhookEvent(
            @Schema(description = "포트원이 보낸 결제 이벤트 종류", example = "Transaction.Paid") String type,
            @Schema(description = "포트원이 보낸 이벤트 시각", example = "2026-11-22T05:30:00Z") String timestamp,
            @Schema(description = "포트원이 보낸 상점과 주문 식별 정보") PortOneWebhookData data
    ) {}

    @Schema(name = "PortOneWebhookData")
    private record PortOneWebhookData(
            @Schema(description = "이벤트가 발생한 포트원 상점 ID") String storeId,
            @Schema(description = "결제 요청 응답 data.pgPayment.paymentId와 같은 포트원 주문 ID") String paymentId
    ) {}
}
