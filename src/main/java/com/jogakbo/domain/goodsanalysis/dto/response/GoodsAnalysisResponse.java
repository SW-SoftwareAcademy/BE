package com.jogakbo.domain.goodsanalysis.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class GoodsAnalysisResponse {
    private GoodsAnalysisResponse() {}

    @Schema(name = "GoodsAnalysisSaved")
    public record Saved(Long analysisId, String status, long version, LocalDateTime updatedAt) {}

    @Schema(name = "GoodsAnalysisRun")
    public record Run(Long analysisId, String status, int pollAfterSeconds) {}

    @Schema(name = "GoodsAnalysisListItem")
    public record Item(Long analysisId, String workTitle, String goodsType, String status, int filledFieldCount,
                       int totalFieldCount, List<String> targetCountryCodes, List<String> contentGenres, Long projectId,
                       LocalDateTime updatedAt) {}

    @Schema(name = "GoodsAnalysisCounts")
    public record Counts(long all, long draft, long completed, long analyzing, long failed) {}

    @Schema(name = "GoodsAnalysisList")
    public record ListResult(List<Item> content, com.jogakbo.global.common.PageInfo pageInfo, Counts counts) {}

    @Schema(name = "GoodsAnalysisInputView")
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Input(String workTitle, String workDescription, String goodsType, List<String> contentGenres, String concept,
                        List<String> targetCountryCodes, List<String> targetAgeGroups, String targetGender,
                        Integer productionCost, Integer salePrice, Integer minProductionQuantity, Integer fixedCost,
                        Long proposalId) {}

    @Schema(name = "GoodsAnalysisFailure")
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Failure(
            @Schema(allowableValues = {"AI_TIMEOUT", "AI_OUTPUT_INVALID", "INTERNAL_ERROR", "INPUT_REJECTED"}) String code,
            @Schema(description = "INPUT_REJECTED의 차단 사유. 다른 failure.code에서는 null",
                    allowableValues = {"OFF_TOPIC", "NONSENSE", "INJECTION", "UNSAFE", "OUT_OF_SCOPE", "INSUFFICIENT_DETAILS"}, nullable = true) String reason,
            String message) {}

    @Schema(name = "GoodsAnalysisProjectPrefill")
    public record ProjectPrefill(String title, String goodsType, Integer unitPrice, List<String> shipCountryCodes,
                                 List<Long> imageFileIds) {}

    @Schema(name = "GoodsAnalysisDetail")
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Detail(Long analysisId, String status, long version, Input input,
                         @Schema(description = "COMPLETED에만 있는 분석 결과(노션 A18 result 구조)") Map<String, Object> result,
                         Failure failure, ProjectPrefill projectPrefill, LocalDateTime analyzedAt, LocalDateTime createdAt) {}
}
