package com.jogakbo.domain.notification.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record ArtistOperationNoticeResponse(
        Long noticeId,
        @Schema(description = "작가 앱 알림함에 저장한 알림 ID") Long notificationId,
        Long projectId,
        Delivery delivery,
        Long auditLogId,
        LocalDateTime sentAt,
        @Schema(description = "48시간 뒤 재확인 시각. 직접 쓰기(CUSTOM)는 null") LocalDateTime followUpDueAt,
        @Schema(description = "PENDING 재확인 전 / DUE 재확인 시각이 지났고 미해결 / RESOLVED 공동제작 상태로 해소. CUSTOM은 null")
        String followUpStatus
) {
    public record Delivery(
            @Schema(description = "앱 알림함 저장 결과 STORED. 푸시 도달은 커밋 뒤 별도") String inApp,
            @Schema(description = "이메일 발송 기록 상태 QUEUED/SENT/FAILED") String email
    ) {}
}
