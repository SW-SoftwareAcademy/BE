package com.jogakbo.domain.project.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record ProjectRegistration(
        @NotBlank @Size(max = 100) String title,
        @NotNull GoodsType goodsType,
        @NotNull @Size(min = 1, max = 10) List<@NotNull @Positive Long> imageFileIds,
        @NotNull @Positive Integer unitPrice,
        @NotNull @Positive Long goalAmount,
        @Positive Integer maxQuantityPerPerson,
        @NotNull LocalDate fundingEndDate,
        @NotEmpty List<@NotBlank String> shipCountryCodes,
        @NotNull @Valid GoodsInfo goodsInfo,
        @NotBlank String kStory,
        Map<String, @Size(max = 2000) String> introTexts,
        @Positive Long sourceSurveyId,
        @Positive Long sourceProposalId,
        @Positive Long sourceAnalysisId
) {
    public enum GoodsType { KEYRING, STICKER, POSTCARD, ACRYLIC_STAND, OTHER }

    public record GoodsInfo(@NotBlank @Size(max = 100) String size,
                            @NotBlank @Size(max = 100) String material,
                            @NotBlank @Size(max = 255) String composition) {}
}
