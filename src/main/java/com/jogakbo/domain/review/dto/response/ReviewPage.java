package com.jogakbo.domain.review.dto.response;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jogakbo.domain.translation.dto.LocalizedView;
import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.global.common.PageInfo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

public record ReviewPage(Summary summary, List<Item> content, PageInfo pageInfo) {
    public record Summary(long totalCount, RatingSummary goods, RatingSummary schedule, RatingSummary communication) {}
    public record RatingSummary(
            @Schema(description = "최빈 평가 문구. 후기가 없으면 null. 동률은 문구 오름차순") String topLabel,
            @Schema(description = "해당 항목 전체 후기 중 비율(%), 반올림. 없으면 0") int topRatio,
            List<Distribution> distribution) implements LocalizedView {
        @Override
        public void localize(ObjectNode node, String language) { RatingLabels.localize(node, language, "topLabel"); }
    }
    public record Distribution(String label, int ratio) implements LocalizedView {
        @Override
        public void localize(ObjectNode node, String language) { RatingLabels.localize(node, language, "label"); }
    }
    @TranslationView(type="REVIEW",id="reviewId",fields={"content"})
public record Item(Long reviewId, Reviewer reviewer, Ratings ratings, String content, Project project,
                       LocalDateTime createdAt, int helpfulCount, boolean helpful, List<String> imageUrls,
                       @Schema(description = "로그인한 활성 회원 본인이 작성한 후기인지. 비로그인은 false") boolean mine) {}
    public record Reviewer(String nickname, String profileImageUrl,
                           @Schema(description = "취소·만료·모집실패를 제외한 실제 탑승 공동제작 수(중복 제외)") long participationCount,
                           @Schema(description = "공개 가능한 작성 후기 수") long reviewCount) {}
    public record Ratings(String goods, String schedule, String communication) implements LocalizedView {
        @Override
        public void localize(ObjectNode node, String language) {
            RatingLabels.localize(node, language, "goods", "schedule", "communication");
        }
    }
    @TranslationView(type="PROJECT",id="projectId",fields={"title"})
public record Project(Long projectId, String title, String thumbnailUrl, String artistName) {}
}
