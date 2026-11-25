package com.jogakbo.domain.settlement.controller;
import com.jogakbo.domain.settlement.dto.request.PayoutAccountRequest;
import com.jogakbo.domain.settlement.service.PayoutAccountService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
@RestController @RequiredArgsConstructor @RequestMapping("/api/v1/artists/me/payout-account")
@Tag(name="PayoutAccount",description="작가 판매 대금 수령 계좌")
public class PayoutAccountController {
    private final PayoutAccountService service;
    @GetMapping @Operation(summary="정산 받을 곳 조회",description="은행 계좌는 끝 4자리만 표시합니다. USDC는 연동 대기입니다.")
    public BaseResponse<PayoutAccountService.Destination> get(@Parameter(hidden=true) @AuthenticationPrincipal Long memberId){return BaseResponse.success(service.get(memberId));}
    @PutMapping @Operation(summary="정산 계좌 암호화 저장",description="최초 expectedVersion=0. 예금주의 법적 실명 일치는 검증하지 않습니다. 완료된 정산 계좌 스냅샷에는 영향을 주지 않습니다.")
    public BaseResponse<PayoutAccountService.BankAccount> save(@Parameter(hidden=true) @AuthenticationPrincipal Long memberId,@Valid @RequestBody PayoutAccountRequest input){return BaseResponse.success(service.save(memberId,input));}
}
