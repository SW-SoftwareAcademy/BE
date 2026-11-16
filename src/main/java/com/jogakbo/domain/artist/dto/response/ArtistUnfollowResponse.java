package com.jogakbo.domain.artist.dto.response;

public record ArtistUnfollowResponse(Long artistId, boolean following, int followerCount) {}
