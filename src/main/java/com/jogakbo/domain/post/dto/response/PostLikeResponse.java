package com.jogakbo.domain.post.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record PostLikeResponse(@Schema(example = "501") Long postId,
                               @Schema(example = "true") boolean liked,
                               @Schema(example = "12") int likeCount) {}
