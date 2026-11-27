package com.jogakbo.domain.artist.dto.response;

import com.jogakbo.domain.translation.dto.TranslationView;

import com.jogakbo.domain.artist.entity.Artist;

import java.util.List;
import java.util.Objects;

@TranslationView(type="ARTIST",id="artistId",fields={"introduction"})
public record ArtistListItem(
        Long artistId,
        String name,
        String romanizedName,
        boolean verified,
        String introduction,
        String profileImageUrl,
        int followerCount,
        int activeProjectCount,
        List<String> previewImageUrls,
        boolean following
) {
    public static ArtistListItem from(Artist artist, boolean following, int activeProjectCount, List<String> previews) {
        return new ArtistListItem(artist.getId(), artist.getArtistName(), artist.getRomanizedName(),
                artist.isVerified(), Objects.requireNonNullElse(artist.getIntroduction(), ""),
                artist.getProfileImageUrl(), artist.getFollowerCount(), activeProjectCount, previews, following);
    }
}
