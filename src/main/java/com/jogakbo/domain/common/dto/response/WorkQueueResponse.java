package com.jogakbo.domain.common.dto.response;

import com.jogakbo.global.common.PageInfo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

public record WorkQueueResponse(
        List<Item> content,
        PageInfo pageInfo,
        @Schema(description = "집계 기준 시각") LocalDateTime asOf,
        Counts counts,
        @Schema(description = "원본 기능이 없거나 정책 미정이라 건수를 판단하지 못한 counts 항목. 해당 값은 null이며 0으로 단정하지 않음")
        List<String> unavailableCounts
) {
    public record Item(
            @Schema(description = "ARTIST_APPLICATION/ARTIST_CHANGE/REPORT/PROJECT_WARNING/PAYMENT_ISSUE/REFUND_POLICY_PENDING/REFUND_ACTION_REQUIRED/SETTLEMENT/SUPPORT_INQUIRY")
            String type,
            @Schema(description = "type별 대상 ID(신청·변경 요청·신고 대상·공동제작·결제)") Long targetId,
            @Schema(description = "REPORT는 신고 대상 종류 PROJECT/ARTIST/POST/REVIEW, ARTIST_CHANGE는 NAME_CHANGE/SNS_CHANGE, "
                    + "PROJECT_WARNING은 주의 사유. 그 외 null") String subType,
            String title,
            @Schema(description = "대상 이름(작가·공동제작 등). 없으면 null") String targetName,
            LocalDateTime receivedAt,
            long ageSeconds
    ) {}

    public record Counts(
            long applications,
            long changes,
            @Schema(description = "검토 대기 신고가 있는 대상 수") long reports,
            @Schema(description = "카드 지급이 남은 미완료 정산 건수") Long settlements,
            @Schema(description = "카드 승인·취소 결과 확인이 필요한 결제 수") long paymentIssues,
            @Schema(description = "환불 정책 확정 전에 내려가 아직 환불 대상에 오르지 않은 공동제작 수") long refundPolicyPending,
            @Schema(description = "주의가 필요한 공동제작 수. 작가 알림 뒤 48시간 재확인 전인 같은 사유는 제외") long projectWarnings,
            @Schema(description = "답변 대기 고객 문의 건수") Long supportInquiries,
            @Schema(description = "관리자 환불 처리가 필요한 결제 수(자동 카드 환불 실패·계좌 제출 완료)") long refundActions
    ) {}
}
