package com.jogakbo.domain.survey.dto;

import com.jogakbo.domain.survey.entity.Survey;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class SurveyStudio {
    private SurveyStudio() {}

    public enum Action { OPEN_PROJECT, CANCEL, CLOSE_EARLY }

    @Schema(name = "SurveyStudioDetail")
    public record Detail(@Schema(example = "11") Long surveyId, @Schema(example = "OPEN") Survey.Status status,
                         @Schema(description = "마감 결과를 저장할 때 전달하는 버전", example = "0") long version,
                         @Schema(example = "2026-11-20") LocalDate deadline, @Schema(example = "true") boolean closed,
                         @Schema(description = "굿즈 종류. 공동제작 등록 goodsType에 그대로 보냅니다", example = "KEYRING") String goodsType,
                         @Schema(description = "수요조사 사진과 파일 ID. 공동제작 등록 imageFileIds에 fileId를 보냅니다") List<SurveyImage> images,
                         @Schema(example = "31") long respondentCount, @Schema(example = "54") long requestedQuantity,
                         @Schema(example = "475000") long goalAmount, List<Country> countryResponses,
                         @Schema(description = "전체 수량과 예상 단가를 곱한 참고 금액(원)", example = "567000") BigInteger suggestedProjectAmount,
                         @Schema(description = "진행 중 CLOSE_EARLY, 마감 후 결과 확정 전 OPEN_PROJECT/CANCEL", example = "[\"OPEN_PROJECT\",\"CANCEL\"]")
                         List<Action> allowedActions, LocalDateTime earlyClosedAt) {}

    @Schema(name = "SurveyStudioCountry")
    public record Country(@Schema(example = "JP") String countryCode, @Schema(example = "17") long respondentCount,
                          @Schema(example = "30") long quantity,
                          @Schema(description = "현재 운영 배송비 정책이 등록된 국가", example = "true") boolean shippingSupported) {}

    public record Respondent(@Schema(example = "8") Long memberId, @Schema(example = "까치발") String nickname,
                             @Schema(example = "JP") String countryCode, @Schema(example = "2") int quantity,
                             @Schema(example = "2026-11-20T10:00:00") LocalDateTime respondedAt) {}

    @Schema(name = "SurveyCancellationRequest")
    public record CancelRequest(@NotNull @PositiveOrZero @Schema(description = "관리 상세에서 받은 버전", example = "0") Long expectedVersion,
                                @Size(max = 500) @Schema(description = "팬에게 보여줄 선택 안내 문구", example = "다음 기획에서 만나요.")
                                String artistMessage) {}

    public record Cancelled(@Schema(example = "11") Long surveyId, @Schema(example = "CANCELLED") Survey.Status status,
                            @Schema(description = "알림함에 결과를 저장한 활성 응답자 수", example = "31") long notifiedCount) {}

    @Schema(name="SurveyEarlyClosureRequest")
    public record CloseRequest(@NotNull @PositiveOrZero Long expectedVersion) {}
    @Schema(name="SurveyEarlyClosureResponse")
    public record EarlyClosed(Long surveyId, Survey.Status status, LocalDateTime deadline, LocalDateTime earlyClosedAt,
                              long version, long respondentCount, long requestedQuantity) {}
}
