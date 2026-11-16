package com.jogakbo.domain.artist.dto.response;

import com.jogakbo.domain.artist.entity.ArtistFollow;

public record ArtistFollowNotificationResponse(Long artistId, boolean newProject, boolean productionUpdate) {
    public static ArtistFollowNotificationResponse from(ArtistFollow follow) {
        return new ArtistFollowNotificationResponse(follow.getArtistId(), follow.isNotifyNewProject(),
                follow.isNotifyProductionUpdate());
    }
}
