package com.jogakbo.domain.survey.dto;

import com.jogakbo.domain.project.dto.request.ProjectRegistration.GoodsType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;

public record SurveyRegistration(
        @NotBlank @Size(max = 100) @Schema(example = "달토끼 키링") String title,
        @NotNull @Schema(example = "KEYRING") GoodsType goodsType,
        @NotNull @Size(min = 1, max = 10) @Schema(description = "본인 PROJECT_IMAGE 파일 ID", example = "[41]")
        List<@NotNull @Positive Long> imageFileIds,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid PriceTier> priceTiers,
        @Positive @Schema(example = "5") Integer maxQuantityPerPerson,
        @NotNull @Schema(example = "2027-01-31") LocalDate deadline,
        @NotNull @Positive @Schema(example = "330000") Long goalAmount,
        @Positive @Schema(description = "수요조사 발행과 함께 수락할 본인의 새 굿즈 제안 ID", example = "77") Long sourceProposalId
) {
    public record PriceTier(@NotNull @Positive @Schema(example = "30") Integer minQuantity,
                            @NotNull @Positive @Schema(example = "11000") Integer unitPrice) {}
}
