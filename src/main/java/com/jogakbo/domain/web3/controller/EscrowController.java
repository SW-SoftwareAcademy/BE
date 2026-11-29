package com.jogakbo.domain.web3.controller;

import com.jogakbo.domain.web3.dto.EscrowResponse;
import com.jogakbo.domain.web3.exception.Web3ErrorCode;
import com.jogakbo.domain.web3.service.EscrowQueryService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.exception.CustomException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor @Tag(name="Web3Escrow",description="Base Sepolia 테스트 USDC 에스크로 이벤트 동기화")
public class EscrowController {
    private final EscrowQueryService service;
    @GetMapping("/api/v1/web3/orders/{participationId}/escrow")
    @Operation(summary="본인 뱃표의 체인 에스크로 상태 조회",description="서버가 Base Sepolia에서2블록 확인한 이벤트만 반영합니다. 원화·USDC 금액 및 지갑·기한 스냅샷과 대조하고 중복 처리를 방지합니다. 지갑/주문 조건이 등록되지 않은 뱃표는404,연동이 꺼져 있거나 체인 검증 실패 시503입니다. 이 조회는 외부 챌린지를 생성하지 않습니다.")
    public BaseResponse<EscrowResponse> get(@Parameter(hidden=true) @AuthenticationPrincipal Long memberId,
                                            @PathVariable String participationId) {
        long id;
        try{id=Long.parseLong(participationId);}catch(NumberFormatException invalid){throw new CustomException(Web3ErrorCode.INVALID);}
        if(id<=0)throw new CustomException(Web3ErrorCode.INVALID);
        return BaseResponse.success(service.get(memberId,id));
    }
}
