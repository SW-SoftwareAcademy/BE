package com.jogakbo.domain.report.controller;

import com.jogakbo.domain.report.dto.request.ProjectTakedownRequest;
import com.jogakbo.domain.report.dto.response.ProjectTakedownResponse;
import com.jogakbo.domain.report.service.ProjectTakedownService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/projects")
@Tag(name = "AdminProjectOperations", description = "활성 관리자 전용 공동제작 조치 (Figma E2·F2·F2a·F3)")
@ApiResponse(responseCode = "401", description = "AUTH401: 인증 필요")
@ApiResponse(responseCode = "403", description = "AUTH403: 활성 관리자 권한 필요")
@ApiResponse(responseCode = "400", description = "GLOBAL400 / GLOBAL400_01: 입력 오류")
public class AdminProjectTakedownController {
    private final ProjectTakedownService takedowns;

    @Operation(summary = "관리자 공동제작 내리기 (B14)", description = """
            RECRUITING·PAYMENT·PRODUCTION 공동제작을 TAKEN_DOWN으로 바꿔 팬 탐색에서 빼고 추가 탑승·결제를 막습니다.
            관리자 공동제작 상세(B12)의 version을 expectedVersion으로 보냅니다. SHIPPED·FAILED는 409입니다.
            이미 내려간 공동제작에 다시 요청하면 상태를 바꾸지 않고 같은 결과를 돌려줍니다.
            유효 탑승자에게 앱 알림, 작가에게 사유 알림을 보내고 처리 기록에 남깁니다. 뱃표·결제·원문은 삭제하지 않습니다.
            환불 대상(E2 전원 / F2a 미발송 나라)이 미확정이라 POLICY_PENDING 환불 작업만 저장하고 실제 환불은 실행하지 않습니다.
            refundablePaymentCount는 정책 확정 전까지 null입니다. 신고 처리 화면의 오래된 버전은 409로 막습니다.
            """)
    @ApiResponse(responseCode = "404", description = "PROJECT404_50: 공동제작 없음")
    @ApiResponse(responseCode = "409", description = "PROJECT409_50: 버전 충돌 또는 내릴 수 없는 상태")
    @ApiResponse(responseCode = "200", description = "요청 성공", useReturnTypeSchema = true)
    @PostMapping("/{projectId}/takedown")
    public BaseResponse<ProjectTakedownResponse> takeDown(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable Long projectId, @Valid @RequestBody ProjectTakedownRequest request) {
        return BaseResponse.success(takedowns.takeDown(adminId, projectId, request));
    }
}
