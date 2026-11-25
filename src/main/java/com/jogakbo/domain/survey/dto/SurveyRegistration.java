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
        String description,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Valid @Schema(description = "팬 상세에 표시할 예상 사양과 배송 안내. 실제 공동제작의 배송 정책과 독립적인 선택 정보")
        Spec spec
) {
    public record Spec(
            @Schema(description = "예상 사양. 선택 입력, UTF-8 65535바이트 이내", example = "5×7cm 아크릴") String description,
            @Size(max = 249) @Schema(description = "예상 배송 국가의 대문자 두 글자 코드. 중복 불가, 실제 배송 지원을 보장하지 않음", example = "[\"JP\",\"US\"]")
            List<@NotNull @Pattern(regexp = "[A-Z]{2}") String> shipCountryCodes,
            @Schema(description = "예상 배송 안내. 선택 입력, UTF-8 65535바이트 이내") String shipNote) {}

    public record PriceTier(@NotNull @Positive @Schema(description = "이 단가를 적용할 전체 희망 최소 수량", example = "30") Integer minQuantity,
                            @NotNull @Positive @Schema(description = "이 구간의 상품 한 개 예상 가격(원)", example = "11000") Integer unitPrice) {}
}
