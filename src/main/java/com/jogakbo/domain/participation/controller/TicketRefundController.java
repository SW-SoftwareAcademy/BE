package com.jogakbo.domain.participation.controller;

import com.jogakbo.domain.participation.dto.request.RefundRequests;
import com.jogakbo.domain.participation.dto.response.TicketRefund;
import com.jogakbo.domain.participation.service.PaymentRefundOperationService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.jogakbo.domain.participation.controller.BoardingController.positiveId;

@RestController
@RequestMapping("/api/v1/participations")
@Tag(name = "BoatTicket", description = "뱃표")
@RequiredArgsConstructor
public class TicketRefundController {
    private final PaymentRefundOperationService service;

    @Operation(summary = "환불 계좌 제출", description = """
            카드로 자동 환불하지 못해 운영팀이 계좌 입력을 요청한 뱃표(결제 정보 refund.accountInputAvailable=true)에 환불받을 계좌를 제출합니다.
            계좌번호는 암호화 저장하고 응답에는 끝 4자리만 보여 줍니다. 이체 완료 전까지 다시 제출해 고칠 수 있습니다.
            expectedVersion은 GET /api/v1/participations/{participationId}/payment 의 refund.version입니다.""")
    @PutMapping("/{participationId}/refund-account")
    public BaseResponse<TicketRefund> submit(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "환불 계좌 입력 요청을 받은 뱃표의 participationId",
                    schema = @Schema(type = "integer", format = "int64", minimum = "1"), example = "9044") @PathVariable String participationId,
            @Valid @RequestBody RefundRequests.AccountSubmission input) {
        return BaseResponse.success(service.submitAccount(memberId, positiveId("participationId", participationId), input));
    }
}
