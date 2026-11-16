package com.jogakbo.domain.artist.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record FollowedArtistResponse(
        Long artistId,
        String name,
        boolean verified,
        String profileImageUrl,
        @Schema(description = "진행 중인 배 수. 공동제작 연동 전에는 0을 반환합니다.")
        int activeProjectCount,
        boolean notificationEnabled,
        @Schema(description = "읽지 않은 새 소식 여부. 게시물 연동 전에는 false를 반환합니다.")
        boolean hasNewPost
) {
    public FollowedArtistResponse(Long artistId, String name, boolean verified, String profileImageUrl,
                                  boolean notificationEnabled) {
        this(artistId, name, verified, profileImageUrl, 0, notificationEnabled, false);
    }
}
