package com.jogakbo.domain.ranking;

import com.jogakbo.domain.artist.entity.Artist;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public final class RankingResponses {
    private RankingResponses() {}

    public enum Change { UP, DOWN, SAME, NEW }

    public record Artists(RankingMode criteria, String requestedCountryCode, String appliedCountryCode,
                          boolean fallbackToAll, LocalDate periodStart, LocalDate periodEnd, List<ArtistRank> rankings) {}

    public record ArtistRank(int rank, Change changeType, Integer changeValue, ArtistCard artist,
                             long metricValue, boolean following) {}

    public record ArtistCard(Long artistId, String name, String romanizedName, boolean verified,
                             String introduction, String profileImageUrl) {
        static ArtistCard from(Artist artist) {
            return new ArtistCard(artist.getId(), artist.getArtistName(), artist.getRomanizedName(), artist.isVerified(),
                    Objects.requireNonNullElse(artist.getIntroduction(), ""), artist.getProfileImageUrl());
        }
    }
}
