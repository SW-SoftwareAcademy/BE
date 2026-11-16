package com.jogakbo.domain.notification.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.global.exception.InvalidInputException;

final class NotificationRequestValues {
    private NotificationRequestValues() {
    }

    static Boolean optionalBoolean(String name, JsonNode value) {
        if (value == null) {
            return null;
        }
        if (!value.isBoolean()) {
            throw new InvalidInputException(name + ": true 또는 false를 입력해 주세요.");
        }
        return value.booleanValue();
    }
}
