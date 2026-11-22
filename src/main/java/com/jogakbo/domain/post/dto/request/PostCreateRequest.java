package com.jogakbo.domain.post.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record PostCreateRequest(
        @Schema(description = "본인이 업로드한 POST_IMAGE 파일 ID 목록. 샘플 완료에는 사진이 필요합니다.")
        @Size(max = 10) List<@NotNull @Positive Long> imageFileIds,
        @Schema(description = "게시물 본문", example = "샘플이 완성됐어요.") @NotBlank @Size(max = 2000) String content,
        @Schema(description = "공동제작을 연결할 때 PROJECT를 선택합니다.", example = "PROJECT") LinkType linkType,
        @Schema(description = "연결할 본인 공동제작 ID", example = "21") @Positive Long linkedProjectId,
        @Schema(description = "연결한 공동제작의 탑승자에게 알림을 보낼지 선택합니다.", defaultValue = "false")
        boolean notifyParticipants,
        @Schema(description = "샘플 완료 사진을 등록할 때 SAMPLE_COMPLETED를 선택합니다.", example = "SAMPLE_COMPLETED")
        Milestone productionMilestone
) {
    public enum LinkType { PROJECT }
    public enum Milestone { SAMPLE_COMPLETED }
}
