package com.jogakbo.domain.project.dto.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record ProjectRegistration(
        @Schema(description = "공동제작에 표시할 제목", example = "달토끼 아크릴 키링") @NotBlank @Size(max = 100) String title,
        @Schema(description = "등록할 굿즈의 종류", example = "KEYRING") @NotNull GoodsType goodsType,
        @Schema(description = "본인이 업로드한 PROJECT_IMAGE 파일 ID 목록")
        @NotNull @Size(min = 1, max = 10) List<@NotNull @Positive Long> imageFileIds,
        @Schema(description = "상품 한 개의 단가. 단위는 원입니다.", example = "12000")
        @NotNull @Positive Integer unitPrice,
        @Schema(description = "모든 국가의 상품대금 목표 합계. 단위는 원입니다.", example = "360000")
        @NotNull @Positive Long goalAmount,
        @Schema(description = "한 사람이 구매할 수 있는 최대 수량입니다. 생략하면 수량 제한을 설정하지 않습니다.", example = "5")
        @Positive Integer maxQuantityPerPerson,
        @Schema(description = "모집이 마감되는 미래 날짜", example = "2026-12-31")
        @NotNull LocalDate fundingEndDate,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "전체 결제 마감 시각. 모집 마감 이후로 설정합니다. 생략하면 모집 마감 후 48시간입니다.",
                example = "2027-01-02T20:00:00")
        LocalDateTime paymentDeadline,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "예상 발송 시작일. 결제 마감 날짜보다 뒤여야 합니다. USDC 안전결제는 이 날짜의 23:59:59(KST)를 발송 기한으로 쓰며, 생략한 공동제작은 안전결제를 열 수 없습니다.",
                example = "2027-02-15")
        LocalDate expectedShippingDate,
        @ArraySchema(arraySchema = @Schema(description = "운영 배송비 정책이 설정된 발송 국가 목록"),
                schema = @Schema(type = "string", allowableValues = {"JP", "US", "PH"}))
        @NotEmpty List<@NotBlank String> shipCountryCodes,
        @Schema(description = "굿즈의 크기·소재·구성 상세") @NotNull @Valid GoodsInfo goodsInfo,
        @Schema(description = "굿즈와 관련된 이야기나 제작 배경", example = "달토끼 설화에서 온 키링이에요.") @NotBlank @Size(max = 16_000) String kStory,
        @Schema(description = "언어별 소개 문구. ko, ja, en 키를 사용할 수 있습니다.")
        Map<String, @Size(max = 2000) String> introTexts,
        @Schema(description = "공동제작으로 전환할 본인 소유의 마감된 수요조사 ID입니다.")
        @Positive Long sourceSurveyId,
        @Schema(description = "발행과 함께 수락할 본인 새 제안 ID. 원본 조사를 함께 보내면 같은 제안이어야 합니다.", example = "77")
        @Positive Long sourceProposalId,
        @Schema(description = "분석 연계 예정 필드입니다. 직접 등록 시 생략합니다.")
        @Positive Long sourceAnalysisId,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @PositiveOrZero @Schema(description = "국가 조회 registrationPolicy.version. 전달하면 정책 변경 시409 재확인을 요구합니다.")
        Long expectedOperationPolicyVersion
) {
    public enum GoodsType { KEYRING, STICKER, POSTCARD, ACRYLIC_STAND, OTHER }

    @Schema(name = "ProjectRegistrationGoodsInfo")
    public record GoodsInfo(
            @Schema(description = "굿즈의 실제 크기와 단위", example = "5 × 7cm") @NotBlank @Size(max = 100) String size,
            @Schema(description = "굿즈에 사용한 소재", example = "아크릴") @NotBlank @Size(max = 100) String material,
            @Schema(description = "제공되는 구성품과 개수", example = "키링 1개") @NotBlank @Size(max = 255) String composition
    ) {}
}
