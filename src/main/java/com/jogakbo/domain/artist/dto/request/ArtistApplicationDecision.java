package com.jogakbo.domain.artist.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record ArtistApplicationDecision(
        @NotNull Decision decision,
        Boolean snsVerificationChecked,
        @Valid Rejection rejection,
        @NotNull @PositiveOrZero Long expectedVersion
) {
    public enum Decision { APPROVED, REJECTED }

    public record Rejection(@NotNull ReasonCode reasonCode, @Size(max = 500) String description) {}

    public enum ReasonCode {
        PORTFOLIO_UNVERIFIABLE, SNS_CODE_NOT_FOUND, GOODS_MISMATCH, OTHER
    }
}
