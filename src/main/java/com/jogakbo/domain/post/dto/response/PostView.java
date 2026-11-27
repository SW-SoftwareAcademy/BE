package com.jogakbo.domain.post.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@TranslationView(type="POST",id="postId",fields={"content"})
public record PostView(@Schema(example = "501") Long postId,
                       @JsonInclude(JsonInclude.Include.NON_NULL) ArtistSummary artist,
                       @Schema(example = "2026-11-20T11:00:00") LocalDateTime createdAt,
                       @Schema(example = "단청 호랑이 밑그림이에요.") String content,
                       @Schema(description = "업로드 순서의 이미지 URL. 이미지가 없으면 빈 배열") List<String> imageUrls,
                       Link link, @Schema(example = "12") int likeCount,
                       @Schema(description = "댓글 기능 도입 전까지 0", example = "0") int commentCount,
                       @Schema(description = "로그인한 팬 본인의 좋아요 여부", example = "false") boolean liked) {

    public enum LinkType { SURVEY, PROJECT }

    @Schema(name = "PostArtistSummary")
    public record ArtistSummary(@Schema(example = "3") Long artistId, @Schema(example = "하린") String name,
                                String profileImageUrl) {}

    @Schema(name = "PostLink")
    @TranslationView(type="PROJECT_SURVEY",id="id",fields={"title"})
public record Link(@Schema(example = "PROJECT") LinkType type, @Schema(example = "21") Long id,
                       String title, String thumbnailUrl, @Schema(example = "2026-11-30") LocalDate deadline) {}
}
