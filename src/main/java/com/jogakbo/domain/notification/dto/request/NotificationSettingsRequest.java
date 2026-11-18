package com.jogakbo.domain.notification.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;

import static com.jogakbo.domain.notification.dto.request.NotificationRequestValues.optionalBoolean;

public record NotificationSettingsRequest(
        @Schema(implementation = Boolean.class, description = "결제 알림") JsonNode paymentAlert,
        @Schema(implementation = Boolean.class, description = "마감 임박 알림") JsonNode deadlineAlert,
        @Schema(implementation = Boolean.class, description = "새 공동제작 알림") JsonNode newProjectAlert,
        @Schema(implementation = Boolean.class, description = "제작 진행 소식 알림") JsonNode productionUpdateAlert,
        @Schema(implementation = Boolean.class, description = "이벤트·혜택 알림") JsonNode marketingAlert
) {
    public Changes changes() {
        return new Changes(optionalBoolean("paymentAlert", paymentAlert),
                optionalBoolean("deadlineAlert", deadlineAlert), optionalBoolean("newProjectAlert", newProjectAlert),
                optionalBoolean("productionUpdateAlert", productionUpdateAlert),
                optionalBoolean("marketingAlert", marketingAlert));
    }

    public record Changes(Boolean paymentAlert, Boolean deadlineAlert, Boolean newProjectAlert,
                          Boolean productionUpdateAlert, Boolean marketingAlert) {
        public Changes {
            if (paymentAlert == null && deadlineAlert == null && newProjectAlert == null
                    && productionUpdateAlert == null && marketingAlert == null) {
                throw new InvalidInputException("변경할 알림 설정을 하나 이상 입력해 주세요.");
            }
        }
    }
}
