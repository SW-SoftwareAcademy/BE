package com.jogakbo.domain.ranking.dto.response;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.ranking.entity.RankingMode;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public final class RankingResponses {
    private RankingResponses() {}

    public enum Change { UP, DOWN, SAME, NEW }

    public record Artists(@Schema(allowableValues = {"FOLLOWER_GROWTH", "BOARDING", "NEW_ARTIST"}) RankingMode criteria,
                          String requestedCountryCode, String appliedCountryCode,
                          boolean fallbackToAll, LocalDate periodStart, LocalDate periodEnd, List<ArtistRank> rankings) {}

    public record ArtistRank(int rank, Change changeType, Integer changeValue, ArtistCard artist,
                             long metricValue, boolean following) {}

    public record ArtistCard(Long artistId, String name, String romanizedName, boolean verified,
                             String introduction, String profileImageUrl) {
        public static ArtistCard from(Artist artist) {
            return new ArtistCard(artist.getId(), artist.getArtistName(), artist.getRomanizedName(), artist.isVerified(),
                    Objects.requireNonNullElse(artist.getIntroduction(), ""), artist.getProfileImageUrl());
        }
    }

    public record Projects(@Schema(allowableValues = {"REALTIME", "WEEKLY", "MONTHLY"}) RankingMode period,
                           String requestedCountryCode, String appliedCountryCode,
                           boolean fallbackToAll, List<ProjectRank> rankings) {}

    public record ProjectRank(int rank, Change changeType, Integer changeValue, ProjectCard project) {}

    public record ProjectCard(Long projectId, String title, String thumbnailUrl, String artistName,
                              int currentQuantity, int goalQuantity, LocalDate deadline) {
        public static ProjectCard from(Project project) {
            return new ProjectCard(project.getId(), project.getTitle(),
                    project.getImageUrls().isEmpty() ? null : project.getImageUrls().getFirst(),
                    project.getArtist().getArtistName(), project.getCurrentQuantity(), project.getGoalQuantity(),
                    project.getFundingEndAt().toLocalDate());
        }
    }
}
