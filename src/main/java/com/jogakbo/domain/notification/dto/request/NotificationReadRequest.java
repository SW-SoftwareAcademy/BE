package com.jogakbo.domain.notification.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static com.jogakbo.domain.notification.dto.request.NotificationRequestValues.optionalBoolean;

public record NotificationReadRequest(
        @Schema(implementation = Long[].class, description = "읽음으로 표시할 알림 ID 목록") JsonNode notificationIds,
        @Schema(implementation = Boolean.class, description = "내 알림을 모두 읽음으로 표시") JsonNode all
) {
    public Selection selection() {
        boolean allSelected = Boolean.TRUE.equals(optionalBoolean("all", all));
        Set<Long> ids = new LinkedHashSet<>();
        if (notificationIds != null && !notificationIds.isNull()) {
            if (!notificationIds.isArray()) {
                throw new InvalidInputException("notificationIds: 배열을 입력해 주세요.");
            }
            for (JsonNode value : notificationIds) {
                if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0) {
                    throw new InvalidInputException("notificationIds: 양의 정수 ID를 입력해 주세요.");
                }
                ids.add(value.longValue());
            }
        }
        if (!allSelected && ids.isEmpty()) {
            throw new InvalidInputException("notificationIds를 입력하거나 all을 true로 보내 주세요.");
        }
        return new Selection(allSelected, List.copyOf(ids));
    }

    public record Selection(boolean all, List<Long> ids) {
    }
}
