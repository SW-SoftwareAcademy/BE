package com.jogakbo.domain.artist.dto.response;

import com.jogakbo.domain.artist.entity.ArtistRequest;

import java.time.LocalDateTime;
import java.util.List;

public final class ArtistApplicationResponse {
    private ArtistApplicationResponse() {}

    public record Submitted(Long applicationId, ArtistRequest.Status status, LocalDateTime appliedAt) {
        public static Submitted from(ArtistRequest request) {
            return new Submitted(request.getId(), request.getStatus(), request.getCreatedAt());
        }
    }

    public record Detail(Long applicationId, ArtistRequest.Status status, LocalDateTime appliedAt, LocalDateTime reviewedAt,
                         String artistName, String snsUrl, String portfolioUrl,
                         List<PortfolioFile> portfolioFiles, Rejection rejection) {}

    public record PortfolioFile(Long fileId, String fileName, String url) {}

    public record Rejection(String title, String description) {}
}
