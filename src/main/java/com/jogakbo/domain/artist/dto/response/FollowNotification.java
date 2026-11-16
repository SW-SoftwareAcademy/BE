package com.jogakbo.domain.artist.dto.response;

import com.jogakbo.domain.artist.entity.ArtistFollow;

public record FollowNotification(boolean newProject, boolean productionUpdate) {
    public static FollowNotification from(ArtistFollow follow) {
        return new FollowNotification(follow.isNotifyNewProject(), follow.isNotifyProductionUpdate());
    }
}
