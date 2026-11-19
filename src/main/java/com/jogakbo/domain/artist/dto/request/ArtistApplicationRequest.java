package com.jogakbo.domain.artist.dto.request;

import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest.Genre;
import com.jogakbo.domain.artist.entity.Artist;
import com.jogakbo.domain.terms.dto.request.AgreementRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ArtistApplicationRequest(
        @NotBlank String artistName,
        @Size(max = 255) String snsUrl,
        @Size(max = 255) String portfolioUrl,
        @Size(max = 3) List<@NotNull @Positive Long> portfolioFileIds,
        @NotNull @Size(min = 4, max = 4) List<@NotNull @Valid AgreementRequest> agreements,
        @Size(max = 50) String romanizedName,
        @Size(max = 2) List<@NotNull Genre> genres,
        @Size(max = 2000) String introduction,
        Artist.Channels channels
) {}
