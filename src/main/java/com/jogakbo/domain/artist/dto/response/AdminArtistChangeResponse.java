package com.jogakbo.domain.artist.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jogakbo.domain.artist.entity.ArtistRequest;
import com.jogakbo.global.common.PageInfo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class AdminArtistChangeResponse {
    private AdminArtistChangeResponse() {}

    public record Search(List<Item> content, PageInfo pageInfo, Map<ArtistRequest.Status, Long> counts) {}

    public record Item(Long requestId, Long artistId, ArtistRequest.Type requestType, ArtistRequest.Status status,
                       String beforeValue, String afterValue, LocalDateTime createdAt, String artistName,
                       LocalDateTime reviewedAt, ArtistApplicationResponse.Rejection rejection) {}

    public record Detail(Long requestId, ArtistRequest.Type requestType, ArtistRequest.Status status, long version,
                         Long artistId, Snapshot before, Snapshot after, String changeReason, boolean duplicateName,
                         long activeProjectCount, LocalDateTime lastApprovedAt, LocalDateTime nextChangeAvailableAt,
                         String verificationCode, SnsReview snsReview, String profileImageUrl, String artistName,
                         LocalDateTime reviewedAt, ArtistApplicationResponse.Rejection rejection) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Snapshot(String artistName, String romanizedName, String snsUrl) {}

    public record SnsReview(boolean verificationChecked, LocalDateTime checkedAt, Long followerCount) {}

    public record Reviewed(Long requestId, ArtistRequest.Status status, Long artistId, LocalDateTime reviewedAt,
                           long affectedProjectCount) {}
}
