package com.jogakbo.domain.artist.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistFollow;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

@TranslationView(type="ARTIST",id="artistId",fields={"introduction","worldview","characters.*.description"})
public record ArtistProfileResponse(
        Long artistId,
        String name,
        String romanizedName,
        boolean verified,
        String coverImageUrl,
        String profileImageUrl,
        int followerCount,
        boolean following,
        FollowNotification followNotification,
        String introduction,
        String worldview,
        List<Artist.CharacterProfile> characters,
        Artist.Channels channels,
        List<String> genres,
        String snsUrl,
        long version
) {
    public static ArtistProfileResponse from(Artist artist, Optional<ArtistFollow> follow) {
        FollowNotification notification = follow.map(FollowNotification::from).orElse(null);
        return new ArtistProfileResponse(artist.getId(), artist.getArtistName(), artist.getRomanizedName(),
                artist.isVerified(), artist.getCoverImageUrl(), artist.getProfileImageUrl(),
                artist.getFollowerCount(), follow.isPresent(), notification,
                Objects.requireNonNullElse(artist.getIntroduction(), ""), artist.getWorldview(),
                Objects.requireNonNullElse(artist.getCharacters(), List.of()),
                Objects.requireNonNullElseGet(artist.getChannels(), () -> new Artist.Channels(null, null)),
                artist.genreCodes(), artist.getSnsUrl(), artist.getVersion());
    }
}
