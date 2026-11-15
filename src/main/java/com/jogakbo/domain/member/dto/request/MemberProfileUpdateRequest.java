package com.jogakbo.domain.member.dto.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.AgeGroup;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;

public class MemberProfileUpdateRequest {
    @Getter
    @Schema(example = "one", description = "한글·영문·숫자 2~10자")
    private String nickname;

    @Getter
    @Schema(example = "TWENTIES")
    private AgeGroup ageGroup;

    private String unsupportedField;

    @JsonAnySetter
    void captureUnsupportedField(String name, JsonNode value) {
        if (unsupportedField == null) {
            unsupportedField = name;
        }
    }

    public void validateFields() {
        if (unsupportedField != null) {
            throw new InvalidInputException(unsupportedField + ": 수정할 수 없는 항목입니다.");
        }
    }
}
