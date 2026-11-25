package com.jogakbo.domain.common.dto.response;

import com.jogakbo.domain.common.entity.OperationAuditLog;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.Map;

public final class AuditLogResponses {
    private AuditLogResponses() {}

    @Schema(name = "AdminAuditLogItem")
    public record Item(Long auditLogId, String actionType, String targetType, Long targetId, String targetTitle,
                       Actor actor, String summary, LocalDateTime occurredAt) {
        public static Item from(OperationAuditLog log) {
            return new Item(log.getId(), log.getActionType(), log.getTargetType(), log.getTargetId(), log.getTargetTitle(),
                    new Actor(log.getActorId(), log.getActorName()), log.getSummary(), log.getOccurredAt());
        }
    }

    public record Actor(Long memberId, String displayName) {}
    public record Target(String type, Long id) {}
    public record NotificationSummary(int participants, int reporters, int artist) {}

    @Schema(name = "AdminAuditLogDetail")
    public record Detail(Long auditLogId, String action, Target target, Long actorId,
                         @Schema(description = "입력된 사유가 없는 설정 변경은 null", nullable = true) String reason,
                         Map<String, Object> before, Map<String, Object> after,
                         NotificationSummary notificationSummary,
                         @Schema(description = "이번 운영 설정 변경에는 환불 작업이 없습니다.", nullable = true) Object refundSummary,
                         LocalDateTime occurredAt) {
        public static Detail from(OperationAuditLog log) {
            return new Detail(log.getId(), log.getActionType(), new Target(log.getTargetType(), log.getTargetId()),
                    log.getActorId(), log.getReason(), log.getBeforeValues(), log.getAfterValues(),
                    new NotificationSummary(0, 0, 0), null, log.getOccurredAt());
        }
    }
}
