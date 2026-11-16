package com.jogakbo.domain.artist.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;

public record ArtistArrivalAlertRequest(
        @Schema(implementation = String.class, example = "달토끼 작가", minLength = 1, maxLength = 30,
                requiredMode = Schema.RequiredMode.REQUIRED)
        JsonNode keyword
) {
    public String keywordValue() {
        if (keyword == null || keyword.isNull()) {
            return null;
        }
        if (!keyword.isTextual()) {
            throw new InvalidInputException("keyword: 문자열을 입력해 주세요.");
        }
        return keyword.textValue();
    }
}
