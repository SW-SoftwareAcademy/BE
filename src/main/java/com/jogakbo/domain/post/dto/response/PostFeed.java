package com.jogakbo.domain.post.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.global.common.PageInfo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

public record PostFeed(@Schema(example = "6") long followingCount, OpenItems openItems,
                       List<PostView> content, PageInfo pageInfo) {
    public record OpenItems(@Schema(example = "4") long totalCount, @Schema(description = "마감이 가까운 열린 항목 최대 3건")
                            List<OpenItem> items) {}

    @Schema(oneOf = {SurveyItem.class, ProjectItem.class})
    public sealed interface OpenItem permits SurveyItem, ProjectItem {}

    @Schema(name = "PostFeedOpenSurvey")
    @TranslationView(type="SURVEY",id="surveyId",fields={"title"})
public record SurveyItem(@Schema(example = "SURVEY") PostView.LinkType type,
                             @Schema(example = "11") Long surveyId, String title, String artistName, Long artistId,
                             String thumbnailUrl, LocalDate deadline, long respondentCount, long requestedQuantity,
                             @Schema(description = "응답했을 때 내 희망 수량", example = "2") Integer myResponseQuantity)
            implements OpenItem {}

    @Schema(name = "PostFeedOpenProject")
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
public record ProjectItem(@Schema(example = "PROJECT") PostView.LinkType type,
                              @Schema(example = "21") Long projectId, String title, String artistName, Long artistId,
                              String thumbnailUrl, LocalDate deadline, int currentQuantity, int goalQuantity,
                              MyParticipation myParticipation) implements OpenItem {}

    @Schema(name = "PostFeedMyParticipation")
    public record MyParticipation(@Schema(example = "19") Long participationId, Integer boardingNumber) {}
}
