package com.jogakbo.domain.survey.controller;

import com.jogakbo.domain.survey.dto.SurveyStudio;
import com.jogakbo.domain.survey.service.SurveyStudioService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import com.jogakbo.global.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/artists/me/surveys")
@Tag(name = "ArtistSurvey", description = "작가 수요조사 관리")
public class ArtistSurveyController {
    private final SurveyStudioService studio;

    @org.springframework.web.bind.annotation.PostMapping("/{surveyId}/early-closure")
    @Operation(summary="내 수요조사 조기 마감",description="본인의 OPEN 조사만 처리하며 응답은 보존합니다. version을 expectedVersion으로 보내세요. 마감 후 기존 공동제작 전환/진행하지 않기 API를 이용할 수 있습니다. 같은 완료 요청 재전송은 중복 변경하지 않습니다.")
    public BaseResponse<SurveyStudio.EarlyClosed> closeEarly(@Parameter(hidden=true) @AuthenticationPrincipal Long id,
            @PathVariable Long surveyId,@jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody SurveyStudio.CloseRequest request) {
        return BaseResponse.success(studio.closeEarly(id,surveyId,request));
    }

    @Operation(summary = "내 수요조사 관리·결과 조회", description = """
            본인 수요조사의 나라별 응답 인원·수량, 배송 정책과 참고 금액을 조회합니다.
            마감 후 결과가 미확정이면 allowedActions에 OPEN_PROJECT와 CANCEL을 반환합니다.
            진행 중에는 CLOSE_EARLY를 반환하며 early-closure API로 응답을 보존하고 조기 마감할 수 있습니다.
            진행하지 않기를 선택할 때 version을 expectedVersion으로 보냅니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 수요조사를 찾을 수 없음")
    @GetMapping("/{surveyId}")
    public BaseResponse<SurveyStudio.Detail> detail(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "수요조사 ID", example = "11") @PathVariable Long surveyId) {
        return BaseResponse.success(studio.detail(memberId, surveyId));
    }

    @Operation(summary = "내 수요조사 응답자 목록 조회", description = """
            본인 수요조사에 응답한 팬을 최근 응답순으로 조회합니다.
            팬 닉네임, 응답 국가, 수량과 응답 시각을 반환합니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 수요조사를 찾을 수 없음")
    @GetMapping("/{surveyId}/responses")
    public BaseResponse<PageResponse<SurveyStudio.Respondent>> respondents(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "수요조사 ID", example = "11") @PathVariable Long surveyId,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0", example = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20", example = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(studio.respondents(memberId, surveyId, PageQuery.parse(page, size)));
    }
}
