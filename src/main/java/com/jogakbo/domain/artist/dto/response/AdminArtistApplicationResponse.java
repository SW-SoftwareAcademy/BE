package com.jogakbo.domain.artist.dto.response;

import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.global.common.PageInfo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class AdminArtistApplicationResponse {
    private AdminArtistApplicationResponse() {}

    public record Search(List<Item> content, PageInfo pageInfo, Map<ArtistRequest.Status, Long> counts) {}

    public record Item(Long applicationId, String artistName, String romanizedName, ArtistRequest.Status status,
                       LocalDateTime appliedAt, List<String> genres, String thumbnailUrl, LocalDateTime reviewedAt) {}

    public record Detail(Long applicationId, Long memberId, ArtistRequest.Status status, long version, String artistName,
                         String romanizedName, String email, String countryCode, List<String> genres, String introduction,
                         Artist.Channels channels, String snsUrl, String verificationCode, boolean verificationChecked,
                         String portfolioUrl, List<PortfolioFile> portfolioFiles, LocalDateTime reviewedAt,
                         ArtistApplicationResponse.Rejection rejection, List<AudienceCountry> audienceCountrySummary,
                         int portfolioFileCount, int portfolioPageCount, List<PreviewPage> portfolioPreviewPages, LocalDateTime appliedAt) {}

    public record PortfolioFile(Long fileId, String fileName, String contentType, String viewUrl) {}
    public record PreviewPage(Long fileId, int pageNumber, String imageUrl) {}
    public record AudienceCountry(String countryCode, long followerCount) {}
    public record Reviewed(Long applicationId, ArtistRequest.Status status, Long artistId, LocalDateTime reviewedAt) {}
}
