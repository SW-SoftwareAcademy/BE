package com.jogakbo.domain.artist.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record FollowedArtistResponse(
        Long artistId,
        String name,
        boolean verified,
        String profileImageUrl,
        @Schema(description = "공개 모집 중·결제 진행·제작 중 공동제작 수. 수요조사·실패·발송 완료 제외")
        int activeProjectCount,
        boolean notificationEnabled,
        @Schema(description = "last_checked_at 이후 게시물이 있으면 true. 없으면 팔로우 시각 기준. 작가 게시물 첫 페이지를 열면 본인의 확인 시각 갱신")
        boolean hasNewPost
) {}
