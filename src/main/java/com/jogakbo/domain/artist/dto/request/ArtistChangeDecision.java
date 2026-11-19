package com.jogakbo.domain.artist.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record ArtistChangeDecision(
        @NotNull ArtistApplicationDecision.Decision decision,
        Boolean snsVerificationChecked,
        @Valid Rejection rejection,
        @NotNull @PositiveOrZero Long expectedVersion
) {
    public record Rejection(@Size(max = 500) String description) {}
}
