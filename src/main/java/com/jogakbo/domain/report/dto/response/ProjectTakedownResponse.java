package com.jogakbo.domain.report.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record ProjectTakedownResponse(
        Long projectId,
        @Schema(description = "TAKEN_DOWN") String status,
        @Schema(description = "내림으로 접수한 환불 일괄 작업 상태. POLICY_PENDING은 환불 범위 미확정") String refundBatchStatus,
        @Schema(description = "확정 정책으로 계산한 환불 대상 결제 건수. 정책 미확정이라 null") Integer refundablePaymentCount,
        @Schema(description = "내림 처리 기록 ID. 인증 해제로 함께 내려간 공동제작은 프로젝트 단위 기록이 없어 null일 수 있음") Long auditLogId
) {}
