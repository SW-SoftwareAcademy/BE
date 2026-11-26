package com.jogakbo.domain.survey.dto;

import com.jogakbo.domain.file.service.ProfileFileService;
import com.jogakbo.domain.survey.entity.Survey;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.Map;

@Schema(name = "SurveyImage", description = "수요조사 사진. 공동제작 등록 imageFileIds에 fileId를 그대로 보낼 수 있습니다")
public record SurveyImage(
        @Schema(description = "작가가 올린 파일 ID. 외부 이미지 등 이 서버 파일이 아니면 null", example = "301", nullable = true) Long fileId,
        @Schema(example = "https://api.timeto.asia/api/v1/files/7f0c.png") String url) {

    public static List<SurveyImage> of(Survey survey, ProfileFileService files) {
        return of(survey.getImageUrls(), files.findOwnedImageFileIds(
                survey.getArtist().getMember().getId(), survey.getImageUrls(), "PROJECT_IMAGE"));
    }

    public static List<SurveyImage> of(List<String> urls, Map<String, Long> fileIds) {
        return (urls == null ? List.<String>of() : urls).stream().map(url -> new SurveyImage(fileIds.get(url), url)).toList();
    }
}
