package com.jogakbo.domain.artist.dto.response;

import com.jogakbo.domain.artist.entity.ArtistRequest;

public record ArtistProfileUpdateResponse(Long artistId, long version, String profileImageUrl, String coverImageUrl,
                                          String name, String romanizedName, PendingChange pendingChangeRequest) {
    public record PendingChange(Long requestId, ArtistRequest.Type type, String requestedArtistName,
                                ArtistRequest.Status status) {}
}
