package com.jogakbo.domain.artist.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record ArtistApplicationDecision(
        @Schema(description = "승인은 APPROVED, 반려는 REJECTED") @NotNull Decision decision,
        @Schema(description = "SNS 인증 코드를 확인했다면 true") Boolean snsVerificationChecked,
        @Schema(description = "반려할 때 입력하는 사유") @Valid Rejection rejection,
        @Schema(description = "심사 상세에서 조회한 version 값") @NotNull @PositiveOrZero Long expectedVersion
) {
    public enum Decision { APPROVED, REJECTED }

    @Schema(name = "ArtistApplicationRejectionRequest")
    public record Rejection(
            @Schema(description = "해당하는 반려 사유 코드") @NotNull ReasonCode reasonCode,
            @Schema(description = "신청자에게 전달할 반려 사유 설명") @Size(max = 500) String description
    ) {}

    public enum ReasonCode {
        PORTFOLIO_UNVERIFIABLE, SNS_CODE_NOT_FOUND, GOODS_MISMATCH, OTHER
    }
}
