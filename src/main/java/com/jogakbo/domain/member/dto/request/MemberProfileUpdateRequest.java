package com.jogakbo.domain.member.dto.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonSetter;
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
    @Schema(description = "프로필에 저장할 연령대", example = "TWENTIES")
    private AgeGroup ageGroup;

    @Getter
    @Schema(example = "1", description = "업로드한 프로필 사진 ID. null을 보내면 프로필 사진을 해제합니다.")
    private Long profileImageFileId;

    private boolean profileImageFileIdPresent;
    private String unsupportedField;

    @JsonSetter
    public void setProfileImageFileId(Long profileImageFileId) {
        this.profileImageFileId = profileImageFileId;
        profileImageFileIdPresent = true;
    }

    public boolean hasProfileImageFileId() {
        return profileImageFileIdPresent;
    }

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
