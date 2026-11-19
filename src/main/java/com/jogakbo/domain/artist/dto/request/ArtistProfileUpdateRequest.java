package com.jogakbo.domain.artist.dto.request;

import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest.Genre;
import com.jogakbo.domain.artist.entity.Artist.CharacterProfile;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ArtistProfileUpdateRequest(
        @NotNull @PositiveOrZero Long expectedVersion,
        String artistName,
        @Size(max = 50) String romanizedName,
        @Size(max = 2000) String introduction,
        @Size(max = 2000) String worldview,
        @Size(max = 5) List<@NotNull CharacterProfile> characters,
        @Size(max = 2) List<@NotNull Genre> genres,
        ChannelChanges channels,
        @Positive Long profileImageFileId,
        @Positive Long coverImageFileId
) {
    public record ChannelChanges(ChannelUrl discord, ChannelUrl kakaoOpenChat) {}
    public record ChannelUrl(String url) {}
}
