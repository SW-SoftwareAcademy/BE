package com.jogakbo.domain.settlement.controller;
import com.jogakbo.domain.settlement.dto.request.SettlementRequests.*;
import com.jogakbo.domain.settlement.service.*;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequiredArgsConstructor @Validated @RequestMapping("/api/v1/admin/settlements")
@Tag(name="AdminSettlement",description="카드 판매 대금 정산 운영")
public class AdminSettlementController {
    private final SettlementQueryService queries;private final AdminSettlementService service;
    @GetMapping @Operation(summary="정산 대기·완료 목록",description="WAITING 탭에는 ON_HOLD를 포함합니다.")
    public BaseResponse<Map<String,Object>> list(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@RequestParam(defaultValue="WAITING") String status,
            @RequestParam(required=false) @Size(max=100) String keyword,@RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size){return BaseResponse.success(queries.adminList(id,status,keyword,page,size));}
    @GetMapping("/{settlementId}") @Operation(summary="정산 상세·발송 근거 조회")
    public BaseResponse<Map<String,Object>> detail(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long settlementId){return BaseResponse.success(queries.adminDetail(id,settlementId));}
    @PostMapping("/{settlementId}/bank-payout-confirmation") @Operation(summary="은행 입금 완료 기록",description="은행에서 이체한 뒤 확인해야 합니다. 실제 이체 API가 아닙니다. 보류 상태에서도 가능하며 되돌릴 수 없습니다. USDC는 연동 대기 유지.")
    public BaseResponse<Map<String,Object>> confirm(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long settlementId,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Confirm input){return BaseResponse.success(service.confirm(id,settlementId,key,input));}
    @PostMapping("/{settlementId}/hold") @Operation(summary="정산 보류·사유 전달")
    public BaseResponse<Map<String,Object>> hold(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long settlementId,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Hold input){return BaseResponse.success(service.hold(id,settlementId,key,input));}
    @PostMapping("/{settlementId}/payout-account-request") @ResponseStatus(HttpStatus.CREATED) @Operation(summary="작가에게 정산 계좌 등록 요청",description="미등록·미완료 정산만, 재요청 간격 24시간.")
    public BaseResponse<Map<String,Object>> account(@Parameter(hidden=true) @AuthenticationPrincipal Long id,@PathVariable @Positive Long settlementId,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody AccountRequest input){return BaseResponse.success(service.requestAccount(id,settlementId,key,input));}
}
