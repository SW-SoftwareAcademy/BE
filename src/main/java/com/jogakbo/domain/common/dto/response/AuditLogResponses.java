package com.jogakbo.domain.common.dto.response;

import com.jogakbo.domain.common.entity.OperationAuditLog;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.Map;

public final class AuditLogResponses {
    private AuditLogResponses() {}

    @Schema(name = "AdminAuditLogItem")
    public record Item(Long auditLogId, @Schema(description="실제 저장되는 조치 코드", allowableValues={"APPROVED","REJECTED","SHIPPING_POLICY_UPDATED","COUNTRY_SUPPORT_CHANGED","MEMBER_SUSPENDED","MEMBER_SUSPENSION_LIFTED","MEMBER_MEMO_ADDED","NO_ISSUE","WARN_ARTIST","REVOKE_VERIFICATION","HIDE_CONTENT","TAKE_DOWN_PROJECT","ARTIST_NOTIFICATION_SENT","BANK_PAYOUT_CONFIRMED","SETTLEMENT_HELD","SETTLEMENT_HOLD_RELEASED","PAYOUT_ACCOUNT_REQUESTED","SUPPORT_ANSWERED","REFUND_ACCOUNT_REQUESTED","BANK_REFUND_CONFIRMED","CARD_APPROVAL_RECHECKED","CARD_APPROVAL_CANCELLATION_REQUESTED","CARD_APPROVAL_CANCELLATION_CHECKED"}) String actionType, String targetType, Long targetId, String targetTitle,
                       Actor actor, String summary, LocalDateTime occurredAt, String category) {
        public static Item from(OperationAuditLog log) {
            return new Item(log.getId(), log.getActionType(), log.getTargetType(), log.getTargetId(), log.getTargetTitle(),
                    new Actor(log.getActorId(), log.getActorName()), displaySummary(log), log.getOccurredAt(), log.getCategory());
        }
    }

    private static String displaySummary(OperationAuditLog log) {
        if(!log.getSummary().equals(log.getActionType()))return log.getSummary();
        return switch(log.getActionType()) {
            case "NO_ISSUE" -> "신고 이상 없음"; case "WARN_ARTIST" -> "작가 경고";
            case "REVOKE_VERIFICATION" -> "작가 인증 해제"; case "HIDE_CONTENT" -> "콘텐츠 숨김";
            case "TAKE_DOWN_PROJECT" -> "공동제작 내리기"; case "BANK_PAYOUT_CONFIRMED" -> "정산 입금 완료";
            case "SETTLEMENT_HELD" -> "정산 보류"; case "PAYOUT_ACCOUNT_REQUESTED" -> "정산 계좌 등록 요청";
            default -> log.getSummary();
        };
    }

    public record Actor(Long memberId, String displayName) {}
    public record Target(String type, Long id) {}
    public record NotificationSummary(int participants, int reporters, int artist) {}

    @Schema(name = "AdminAuditLogDetail")
    public record Detail(Long auditLogId, String action, Target target, Long actorId,
                         @Schema(description = "입력된 사유가 없는 설정 변경은 null", nullable = true) String reason,
                         Map<String, Object> before, Map<String, Object> after,
                         NotificationSummary notificationSummary,
                         @Schema(description = "환불 작업이 없으면 null. POLICY_PENDING은 대상 범위 미정이며 환불 완료를 뜻하지 않습니다.", nullable = true) Object refundSummary,
                         LocalDateTime occurredAt, String targetTitle, String actorName) {
        public static Detail from(OperationAuditLog log) {
            return new Detail(log.getId(), log.getActionType(), new Target(log.getTargetType(), log.getTargetId()),
                    log.getActorId(), log.getReason(), log.getBeforeValues(), log.getAfterValues(),
                    notifications(log.getNotificationSummary()), log.getRefundSummary(), log.getOccurredAt(), log.getTargetTitle(), log.getActorName());
        }

        private static NotificationSummary notifications(Map<String, Object> values) {
            if (values == null) return new NotificationSummary(0, 0, 0);
            return new NotificationSummary(((Number) values.getOrDefault("participants", 0)).intValue(),
                    ((Number) values.getOrDefault("reporters", 0)).intValue(),
                    ((Number) values.getOrDefault("artist", 0)).intValue());
        }
    }
}
