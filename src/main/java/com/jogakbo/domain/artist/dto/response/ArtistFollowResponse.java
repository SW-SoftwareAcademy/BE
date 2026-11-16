package com.jogakbo.domain.artist.dto.response;

public record ArtistFollowResponse(
        Long artistId,
        boolean following,
        int followerCount,
        FollowNotification followNotification
) {}
