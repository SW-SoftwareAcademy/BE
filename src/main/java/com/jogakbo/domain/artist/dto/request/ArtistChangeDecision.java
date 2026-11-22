package com.jogakbo.domain.artist.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record ArtistChangeDecision(
        @Schema(description = "승인은 APPROVED, 반려는 REJECTED") @NotNull ArtistApplicationDecision.Decision decision,
        @Schema(description = "SNS 인증 코드를 확인했다면 true") Boolean snsVerificationChecked,
        @Schema(description = "반려할 때 입력하는 사유") @Valid Rejection rejection,
        @Schema(description = "심사 상세에서 조회한 version 값") @NotNull @PositiveOrZero Long expectedVersion
) {
    @Schema(name = "ArtistChangeRejectionRequest")
    public record Rejection(
            @Schema(description = "변경 요청자에게 전달할 반려 사유") @Size(max = 500) String description
    ) {}
}
