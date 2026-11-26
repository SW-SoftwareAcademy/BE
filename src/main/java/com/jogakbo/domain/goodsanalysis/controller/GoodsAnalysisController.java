package com.jogakbo.domain.goodsanalysis.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.goodsanalysis.dto.request.GoodsAnalysisForm;
import com.jogakbo.domain.goodsanalysis.dto.request.GoodsAnalysisRunRequest;
import com.jogakbo.domain.goodsanalysis.dto.response.GoodsAnalysisResponse;
import com.jogakbo.domain.goodsanalysis.entity.GoodsAnalysisStatus;
import com.jogakbo.domain.goodsanalysis.service.GoodsAnalysisService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
@Tag(name = "GoodsAnalysis", description = "작가 조각비책(굿즈 기획 분석)")
public class GoodsAnalysisController {
    private final GoodsAnalysisService service;

    @Operation(summary = "조각비책 기획 임시 저장 (A15)", description = """
            작성 중인 기획을 DRAFT로 저장합니다. 모든 필드는 선택이며 분석은 실행하지 않습니다.
            contentGenres는 1~3개, targetCountryCodes는 JP/US/PH 중 1~3개, targetAgeGroups는 0~5개이며 중복할 수 없습니다.
            """)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(schema = @Schema(implementation = GoodsAnalysisForm.Doc.class)))
    @ApiResponse(responseCode = "201", description = "저장 완료")
    @ApiResponse(responseCode = "400", description = "허용하지 않는 값")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @PostMapping("/goods-analyses")
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<GoodsAnalysisResponse.Saved> create(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
                                                            @RequestBody JsonNode body) {
        return BaseResponse.success(service.create(memberId, body));
    }

    @Operation(summary = "조각비책 기획 이어 쓰기 (A16)", description = """
            보낸 필드만 바꾸고 null은 선택값 해제입니다. DRAFT·FAILED에서만 수정할 수 있고 FAILED에서 고치면 DRAFT로 돌아갑니다.
            """)
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(schema = @Schema(implementation = GoodsAnalysisForm.PatchDoc.class)))
    @ApiResponse(responseCode = "200", description = "수정 완료")
    @ApiResponse(responseCode = "400", description = "허용하지 않는 값")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 기획을 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "버전이 바뀌었거나 수정할 수 없는 상태")
    @PatchMapping("/goods-analyses/{analysisId}")
    public BaseResponse<GoodsAnalysisResponse.Saved> update(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
                                                            @PathVariable Long analysisId, @RequestBody JsonNode body) {
        return BaseResponse.success(service.update(memberId, positive(analysisId), body));
    }

    @Operation(summary = "조각비책 기획·결과 목록 (A17)", description = """
            본인 기획을 최근 수정순으로 조회합니다. counts는 status 필터와 무관한 상태별 전체 건수입니다.
            filledFieldCount는 분석 필수 입력 6개(작품명·설명·굿즈·장르·콘셉트·나라) 중 채운 수입니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 상태 또는 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @GetMapping("/artists/me/goods-analyses")
    public BaseResponse<GoodsAnalysisResponse.ListResult> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "분석 상태. 생략하면 전체") @RequestParam(required = false) GoodsAnalysisStatus status,
            @Parameter(schema = @Schema(type = "integer", minimum = "0", defaultValue = "0")) @RequestParam(defaultValue = "0") String page,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(service.list(memberId, status, PageQuery.parse(page, size)));
    }

    @Operation(summary = "조각비책 입력·진행·결과 조회 (A18)", description = """
            DRAFT·ANALYZING은 result가 null, FAILED는 failure가 있고, COMPLETED만 result를 돌려줍니다.
            입력 차단 시 failure.code=INPUT_REJECTED, failure.reason=OFF_TOPIC/NONSENSE/INJECTION/UNSAFE/OUT_OF_SCOPE/INSUFFICIENT_DETAILS입니다.
            다른 실패 코드에서는 failure.reason이 null입니다. FAILED에서 입력을 수정하면 DRAFT로 돌아갑니다.
            result는 분석 시점에 저장한 값이라 공공데이터가 갱신돼도 바뀌지 않습니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 기획을 찾을 수 없음")
    @GetMapping("/goods-analyses/{analysisId}")
    public BaseResponse<GoodsAnalysisResponse.Detail> detail(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
                                                             @PathVariable Long analysisId) {
        return BaseResponse.success(service.detail(memberId, positive(analysisId)));
    }

    @Operation(summary = "조각비책 분석 요청·재시도 (A19)", description = """
            필수 입력과 상태·버전을 확인하고 ANALYZING으로 바꾼 뒤 202를 돌려줍니다. 분석은 커밋 뒤 비동기로 진행됩니다.
            ANALYZING 중 같은 요청은 진행 중인 작업을 돌려줍니다. COMPLETED 재분석은 새 기획(A15)으로 요청합니다.
            """)
    @ApiResponse(responseCode = "202", description = "분석 접수")
    @ApiResponse(responseCode = "400", description = "필수 입력 누락 또는 입력 규칙 위반(설명 10자·콘셉트 2자 미만, 반복·기호뿐인 입력). GLOBAL400, 필드: 사유. 분석 가능한 기획에 섞인 무관한 질문·지시는 무시합니다.")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 기획을 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "버전이 바뀌었거나 분석할 수 없는 상태")
    @PostMapping("/goods-analyses/{analysisId}/analysis")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public BaseResponse<GoodsAnalysisResponse.Run> run(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
                                                       @PathVariable Long analysisId, @RequestBody @Valid GoodsAnalysisRunRequest request) {
        return BaseResponse.success(service.run(memberId, positive(analysisId), request.expectedVersion()));
    }

    private static Long positive(Long id) {
        if (id == null || id < 1) throw new com.jogakbo.global.exception.InvalidInputException("analysisId: 양의 정수로 입력해 주세요.");
        return id;
    }
}
