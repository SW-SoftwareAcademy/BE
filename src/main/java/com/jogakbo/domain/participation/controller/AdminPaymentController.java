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
    @GetMapping @Operation(summary="결제·환불 목록")
    public BaseResponse<AdminPaymentResponses.Page> list(@Parameter(hidden=true) @AuthenticationPrincipal Long id,
            @RequestParam(defaultValue="ACTION_REQUIRED") AdminPaymentQueryService.Bucket bucket,@RequestParam(required=false) @Size(max=100) String keyword,
            @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size){return BaseResponse.success(json.convertValue(service.list(id,bucket,keyword,page,size), AdminPaymentResponses.Page.class));}
    @GetMapping("/{paymentId}") @Operation(summary="결제 운영 상세",description="실제 원장과 PG 영수증 검증값만 표시합니다. 환불 견적·USDC 장부는 연동 대기이며 결제 재시도를 실행하지 않습니다.")
    public BaseResponse<AdminPaymentResponses.Detail> detail(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long paymentId){return BaseResponse.success(json.convertValue(service.detail(id,paymentId), AdminPaymentResponses.Detail.class));}
}
