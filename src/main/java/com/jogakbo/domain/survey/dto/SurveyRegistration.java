package com.jogakbo.domain.survey.dto;

import com.jogakbo.domain.project.dto.request.ProjectRegistration.GoodsType;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;

public record SurveyRegistration(
        @NotBlank @Size(max = 100) @Schema(description = "수요조사에 표시할 제목", example = "달토끼 키링") String title,
        @NotNull @Schema(description = "등록할 굿즈의 종류", example = "KEYRING") GoodsType goodsType,
        @NotNull @Size(min = 1, max = 10) @Schema(description = "본인 PROJECT_IMAGE 파일 ID", example = "[41]")
        List<@NotNull @Positive Long> imageFileIds,
        @Schema(description = "전체 희망 수량 구간별 예상 단가") @NotEmpty @Size(max = 100) List<@NotNull @Valid PriceTier> priceTiers,
        @Positive @Schema(description = "한 사람이 응답할 수 있는 최대 수량", example = "5") Integer maxQuantityPerPerson,
        @NotNull @Schema(description = "수요조사가 마감될 날짜. YYYY-MM-DD 형식입니다.", example = "2027-01-31") LocalDate deadline,
        @NotNull @Positive @Schema(description = "수요조사의 목표 상품대금(원)", example = "330000") Long goalAmount,
        @Positive @Schema(description = "수요조사 발행과 함께 수락할 본인의 새 굿즈 제안 ID", example = "77") Long sourceProposalId,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "나룻배 카드의 소개 문구. 선택 입력, 생략·공백은 null. TEXT 저장 한도(UTF-8 65535바이트) 이내")
        String description
) {
    public record PriceTier(@NotNull @Positive @Schema(description = "이 단가를 적용할 전체 희망 최소 수량", example = "30") Integer minQuantity,
                            @NotNull @Positive @Schema(description = "이 구간의 상품 한 개 예상 가격(원)", example = "11000") Integer unitPrice) {}
}
