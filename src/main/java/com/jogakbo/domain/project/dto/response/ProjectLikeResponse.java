package com.jogakbo.domain.project.dto.response;

public record ProjectLikeResponse(Long projectId, boolean liked, int likeCount) {}
