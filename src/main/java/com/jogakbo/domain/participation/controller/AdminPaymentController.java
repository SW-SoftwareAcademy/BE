package com.jogakbo.domain.participation.controller;
import com.jogakbo.domain.participation.service.AdminPaymentQueryService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.participation.dto.response.AdminPaymentResponses;
@RestController @RequiredArgsConstructor @Validated @RequestMapping("/api/v1/admin/payments")
@Tag(name="AdminPayment",description="결제·환불 운영 조회")
public class AdminPaymentController {
    private final ObjectMapper json;
    private final AdminPaymentQueryService service;
    private final com.jogakbo.domain.participation.service.CardCheckoutService checkout;
    @PostMapping("/{paymentId}/approval-confirmation")
    @Operation(summary="카드 승인 재확인", description="관리자만 같은 PG 주문을 재조회합니다. 금액/통화/상점/채널/승인시각/좌석을 검증한 경우에만 PAID로 확정합니다. 새 청구나 새 주문을 만들지 않으며 결제를 다시 시도하는 API가 아닙니다. FAILED/WAITING이면 팬이 기존 앱 SDK에서 결제를 진행해야 합니다. 검증을 통과하지 못한 승인은 팬의 결제 완료 확인과 같은 규칙으로 PG 전액 취소가 요청될 수 있습니다.")
    public BaseResponse<com.jogakbo.domain.participation.dto.response.CardCheckout.Result> recheck(
            @Parameter(hidden=true) @AuthenticationPrincipal Long adminId, @PathVariable @Positive long paymentId) {
        return BaseResponse.success(checkout.adminRecheck(adminId,paymentId));
    }
    @PostMapping("/{paymentId}/approval-cancellation")
    @Operation(summary="확인 필요 카드 승인 취소", description="관리자만 미확정 승인 보류 건을 PG 원본과 대조해 전액 취소 요청하고 다시 조회합니다. 사유(reason)는 필수이며 감사 로그에 남습니다. PG 전액 취소가 확인될 때만 CANCELLED입니다. 승인 재확인으로 지금 PAID가 확정될 수 있는 건은 409(PAYMENT409_07)로 거절하니 먼저 승인 재확인을 사용하세요. 취소가 끝난 뱃표는 같은 주문으로 카드 재결제를 할 수 없습니다. 확정 PAID 환불은 기존 환불 절차를 사용합니다. 같은 주문의 PG 취소는 멱등 처리됩니다.")
    public BaseResponse<com.jogakbo.domain.participation.dto.response.CardCheckout.Result> cancelApproval(
            @Parameter(hidden=true) @AuthenticationPrincipal Long adminId, @PathVariable @Positive long paymentId,
            @RequestBody @jakarta.validation.Valid ApprovalCancellationRequest request) {
        return BaseResponse.success(checkout.adminCancelApproval(adminId,paymentId,request.reason().strip()));
    }
    @io.swagger.v3.oas.annotations.media.Schema(name="AdminCardApprovalCancellationRequest")
    public record ApprovalCancellationRequest(
            @io.swagger.v3.oas.annotations.media.Schema(description="취소 사유(감사 로그에 저장). 공백만 불가", example="PG 승인이 주문과 일치하지 않음")
            @NotBlank @Size(max=300) String reason) {}
    @GetMapping @Operation(summary="결제·환불 목록")
    public BaseResponse<AdminPaymentResponses.Page> list(@Parameter(hidden=true) @AuthenticationPrincipal Long id,
            @RequestParam(defaultValue="ACTION_REQUIRED") AdminPaymentQueryService.Bucket bucket,@RequestParam(required=false) @Size(max=100) String keyword,
            @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size){return BaseResponse.success(json.convertValue(service.list(id,bucket,keyword,page,size), AdminPaymentResponses.Page.class));}
    @GetMapping("/{paymentId}") @Operation(summary="결제 운영 상세",description="실제 원장과 PG 영수증 검증값만 표시합니다. 환불 견적·USDC 장부는 연동 대기이며 결제 재시도를 실행하지 않습니다.")
    public BaseResponse<AdminPaymentResponses.Detail> detail(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long paymentId){return BaseResponse.success(json.convertValue(service.detail(id,paymentId), AdminPaymentResponses.Detail.class));}
}
