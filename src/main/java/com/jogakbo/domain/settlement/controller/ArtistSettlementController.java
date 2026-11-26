package com.jogakbo.domain.settlement.controller;
import com.jogakbo.domain.settlement.service.SettlementQueryService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.jogakbo.domain.settlement.dto.ArtistSettlementResponses;
@RestController @RequiredArgsConstructor @Validated @RequestMapping("/api/v1/artists/me/settlements")
@Tag(name="ArtistSettlement",description="본인 판매·정산 조회")
public class ArtistSettlementController {
    private final SettlementQueryService service;
    @GetMapping @Operation(summary="내 정산 목록",description="합계와 지급 대상은 카드 순액입니다. USDC는 별도 연동 대기로 표시합니다. 생성 전 금액은 null입니다.")
    public BaseResponse<ArtistSettlementResponses.Page> list(@Parameter(hidden=true) @AuthenticationPrincipal Long memberId,@RequestParam(required=false) String month,
            @RequestParam(defaultValue="0") @Min(0) @Max(1000000) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size){return BaseResponse.success(service.mine(memberId,month,page,size));}
    @GetMapping("/{settlementId}") @Operation(summary="내 정산 상세")
    public BaseResponse<ArtistSettlementResponses.Detail> detail(@Parameter(hidden=true) @AuthenticationPrincipal Long memberId,@PathVariable @Positive Long settlementId){return BaseResponse.success(service.artistDetail(memberId,settlementId));}
}
