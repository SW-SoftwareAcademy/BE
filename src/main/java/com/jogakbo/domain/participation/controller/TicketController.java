package com.jogakbo.domain.participation.controller;

import com.jogakbo.domain.participation.dto.request.TicketListRequest;
import com.jogakbo.domain.participation.dto.response.TicketCancellation;
import com.jogakbo.domain.participation.dto.response.TicketDetails;
import com.jogakbo.domain.participation.dto.response.TicketList;
import com.jogakbo.domain.participation.dto.response.TicketPaymentDetails;
import com.jogakbo.domain.participation.dto.response.TicketReceipt;
import com.jogakbo.domain.participation.service.TicketLifecycleService;
import com.jogakbo.domain.participation.service.TicketQueryService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.jogakbo.domain.participation.controller.BoardingController.positiveId;

@RestController
@RequestMapping("/api/v1/participations")
@Tag(name = "BoatTicket", description = "뱃표")
@RequiredArgsConstructor
public class TicketController {
    private final TicketLifecycleService lifecycle;
    private final TicketQueryService queries;

    @Operation(summary = "내 뱃표 목록 조회", description = """
            본인 뱃표를 상태별로 필터링합니다. 화면의 상태 표시는 displayState를 사용합니다.
            counts는 선택한 탭 전체를 화면 표시 상태별로 집계합니다. 일반 미결제의 개인/전체 결제기한이 지나면 결제 대기 칩과 ACTIVE 목록에서 제외하고 PAST/PAYMENT_EXPIRED로 표시합니다. PG 승인·취소 확인 중인 보류 건은 임의 만료시키지 않습니다.
            """)
    @GetMapping("/me")
    public BaseResponse<TicketList> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "`ACTIVE`는 진행 중, `PAST`는 지난 뱃표를 조회합니다.",
                    schema = @Schema(allowableValues = {"ACTIVE", "PAST"}, defaultValue = "ACTIVE"))
            @RequestParam(defaultValue = "ACTIVE") String tab,
            @Parameter(description = """
                    생략하면 선택한 탭의 전체 뱃표를 조회합니다. 탭과 맞지 않는 상태를 선택하면 400을 반환합니다.

                    - `ACTIVE`: `BOARDING`(탑승 중), `WAITING`(대기 중), `PAYMENT_PENDING`(결제 대기),
                      `DEPARTURE_PENDING`(출항 대기), `DEPARTED`(출항 완료)
                    - `PAST`: `RECEIVED`(수령 완료), `RECRUIT_FAILED`(모집 실패), `PAYMENT_EXPIRED`(결제기한 초과), `CANCELLED_OR_FAILED`(취소·마감·실패)
                    """,
                    schema = @Schema(allowableValues = {"BOARDING", "WAITING", "PAYMENT_PENDING",
                            "DEPARTURE_PENDING", "DEPARTED", "PRODUCTION", "SHIPPED", "RECEIVED", "RECRUIT_FAILED", "PAYMENT_EXPIRED", "CANCELLED_OR_FAILED"}), example = "DEPARTED")
            @RequestParam(required = false) String status,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(queries.list(memberId, TicketListRequest.parse(tab, status, page, size)));
    }

    @Operation(summary = "뱃표 상세 조회", description = """
            본인 뱃표의 실제 저장된 제작·발송 이력과 latestProjectUpdate(연결된 최신 공개 작가 게시물)를 반환합니다.
            delivery.leg=INTERNATIONAL이며 carrier/trackingNumber/trackingUrl은 국가 물류센터까지의 국제 구간입니다.
            trackingUrl은 저장 링크를 우선하고, 생략된 EMS 13자리 번호는 공식 조회 링크를 자동 생성합니다.
            지원하지 않는 업체는 링크가 null입니다. 앱은 유효한 링크가 있을 때 외부 브라우저로 엽니다.
            물류센터 도착·현지 배송 이벤트는 수집하지 않으므로 arrivedAtHub/localDelivery는 null이고
            ARRIVED_AT_HUB/LOCAL_DELIVERY 타임라인 날짜와 current를 합성하지 않습니다.
            receivedAt은 팬 본인이 실제 수령 후 확인한 시각이며 배송사의 배달 완료 이벤트와 다릅니다.
            뱃표·결제 원상태는 보존합니다. project.status=TAKEN_DOWN이면 결제 버튼을 차단하고
            프로젝트 상세 refundStatus를 확인합니다. 미완료 환불을 완료로 표시하지 않습니다.
            """)
    @GetMapping("/{participationId}")
    public BaseResponse<TicketDetails> detail(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "내 뱃표 목록에 있는 탑승 ID", schema = @Schema(type = "integer", format = "int64")) @PathVariable String participationId) {
        return BaseResponse.success(queries.detail(memberId, positiveId("participationId", participationId)));
    }

    @Operation(summary = "탑승 취소", description = "결제 전의 탑승 또는 대기를 취소합니다.")
    @DeleteMapping("/{participationId}")
    public BaseResponse<TicketCancellation> cancel(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "내 뱃표 목록에 있는 탑승 ID", schema = @Schema(type = "integer", format = "int64")) @PathVariable String participationId) {
        return BaseResponse.success(lifecycle.cancel(memberId, positiveId("participationId", participationId)));
    }

    @Operation(summary = "수령 확인", description = """
            실제 굿즈를 받은 팬 본인이 발송 완료 뱃표를 수령 완료로 확인합니다.
            이미 수령한 뱃표의 재요청은 같은 receivedAt을 반환합니다. 다른 팬의 뱃표는 404입니다.
            배송 조회 링크 방문이나 국제 발송만으로 자동 수령 처리하지 않습니다. 자동 수령 기간은 없습니다.
            성공 후 진행 중/지난 뱃표 목록과 상세를 다시 조회하세요.
            """)
    @PostMapping("/{participationId}/receipt")
    public BaseResponse<TicketReceipt> receive(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "내 뱃표 목록에 있는 탑승 ID", schema = @Schema(type = "integer", format = "int64")) @PathVariable String participationId) {
        return BaseResponse.success(lifecycle.receive(memberId, positiveId("participationId", participationId)));
    }

    @Operation(summary = "뱃표 결제 정보 조회", description = """
            결제가 열린 본인 뱃표의 확정 금액과 상태를 읽습니다. 경로에 내 뱃표 목록 또는 탑승 응답의 `participationId`를 넣으세요.
              project.status=TAKEN_DOWN이면 pgPayment를 제공하지 않습니다. 과거 내역 조회만 허용하며 결제창을 열지 않습니다.
            `method.type`이 `CARD`인 뱃표는 ‘지금 결제하기’를 눌렀을 때 같은 뱃표 ID로 카드 결제를 요청합니다.
            상품·배송·세금의 원화 기준 내역은 `amounts`에서 확인합니다. 카드 주문 생성 후 `charge`는 저장된 실제 청구액입니다.
            `displayAmounts`는 사용자 표시 통화의 참고 금액이며 실제 청구액이 아닙니다.
            CARD는 `checkoutState`로 완료 확인과 같은 상태를 읽고 `canPay=true`일 때 POST로 결제창 준비를 요청합니다.
            재시도용 `pgPayment.locale`은 회원 선택 국가에 따른 SDK 결제창 언어이며 POST 준비 응답과 같은 규칙을 사용합니다.
            `REVIEW_REQUIRED`·`CANCELLED`·`PAID`·`REFUNDED`·`EXPIRED`는 다시 결제창을 열지 않습니다.
            개인 기한은 최초 배정/승격부터 최대 24시간이며 `paymentDeadline`은 전체 기한과 개인 기한 중 빠른 시각입니다.
            자동결제·저장 카드 등록·12시간 자동 재시도는 현재 단건 계약에 포함하지 않습니다.
            """)
    @GetMapping("/{participationId}/payment")
    public BaseResponse<TicketPaymentDetails> payment(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "내 뱃표 목록 또는 탑승 응답의 participationId",
                    schema = @Schema(type = "integer", format = "int64", minimum = "1"), example = "27") @PathVariable String participationId) {
        return BaseResponse.success(queries.payment(memberId, positiveId("participationId", participationId)));
    }
}
