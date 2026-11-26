package com.jogakbo.domain.common.controller;

import com.jogakbo.domain.common.dto.response.WorkQueueResponse;
import com.jogakbo.domain.common.service.AdminWorkQueueService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/work-queue")
@Tag(name = "AdminWorkQueue", description = "활성 관리자 전용 처리 대기 (Figma B1·B1a)")
@ApiResponse(responseCode = "401", description = "AUTH401: 인증 필요")
@ApiResponse(responseCode = "403", description = "AUTH403: 활성 관리자 권한 필요")
@ApiResponse(responseCode = "400", description = "GLOBAL400: 페이지 입력 오류")
public class AdminWorkQueueController {
    private final AdminWorkQueueService workQueue;

    @Operation(summary = "관리자 처리 대기 대시보드 (B01)", description = """
            작가 신청·정보 변경 요청 심사 대기, 검토 대기 신고 대상, 카드 승인·취소 확인이 필요한 결제,
            내림 뒤 환불 범위 정책을 기다리는 공동제작, 주의 공동제작을 가장 오래 기다린 순(receivedAt 오름차순)으로 합칩니다.
            주의 공동제작은 관리자 공동제작 목록의 주의 조건과 같고, 같은 사유로 작가에게 알린 뒤 48시간 재확인 전이면 제외합니다.
            counts는 메뉴 배지와 같은 조건의 전체 건수입니다. 카드 지급이 남은 미완료 정산과 답변 대기 고객 문의도 포함합니다.
            모두 처리하면 content는 빈 배열입니다(B1a). page0, size20(최대100). 조회만 하며 상태를 바꾸지 않습니다.
            """)
    @ApiResponse(responseCode = "200", description = "요청 성공", useReturnTypeSchema = true)
    @GetMapping
    public BaseResponse<WorkQueueResponse> queue(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @RequestParam(defaultValue = "0") String page, @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(workQueue.queue(adminId, PageQuery.parse(page, size)));
    }
}
