package com.jogakbo.domain.artist.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;

public record ArtistFollowNotificationRequest(
        @Schema(implementation = Boolean.class, description = "새 공동제작 알림", example = "true") JsonNode newProject,
        @Schema(implementation = Boolean.class, description = "제작 진행 소식 알림", example = "false") JsonNode productionUpdate
) {
    public Boolean newProjectValue() {
        return optionalBoolean("newProject", newProject);
    }

    public Boolean productionUpdateValue() {
        return optionalBoolean("productionUpdate", productionUpdate);
    }

    private static Boolean optionalBoolean(String name, JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isBoolean()) {
            throw new InvalidInputException(name + ": true 또는 false를 입력해 주세요.");
        }
        return value.booleanValue();
    }
}
