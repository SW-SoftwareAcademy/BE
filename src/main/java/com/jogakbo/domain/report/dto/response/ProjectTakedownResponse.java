package com.jogakbo.domain.report.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record ProjectTakedownResponse(
        Long projectId,
        @Schema(description = "TAKEN_DOWN") String status,
        @Schema(description = """
                환불 진행 요약. NO_REFUND 환불할 결제 없음, IN_PROGRESS 카드 자동 환불 중, ACTION_REQUIRED 관리자 처리 필요,
                INTEGRATION_PENDING USDC 환불 연동 대기, COMPLETED 완료, POLICY_PENDING 정책 확정 전에 내려간 옛 작업""") String refundBatchStatus,
        @Schema(description = "아직 발송하지 않은 나라의 PAID 결제 중 환불 대상 건수. 이미 내려간 배를 다시 요청하면 null") Integer refundablePaymentCount,
        @Schema(description = "내림 처리 기록 ID. 인증 해제로 함께 내려간 공동제작은 프로젝트 단위 기록이 없어 null일 수 있음") Long auditLogId
) {}
