package com.jogakbo.domain.survey.controller;

import com.jogakbo.domain.survey.dto.SurveyRegistration;
import com.jogakbo.domain.survey.service.SurveyService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/surveys")
@Tag(name = "Survey", description = "공동제작 수요조사")
public class SurveyController {
    private final SurveyService surveys;

    @Operation(summary = "수요조사 열기", description = """
            승인된 작가가 공동제작과 독립적으로 수요조사를 엽니다.
            마감 시각부터 공동제작 목록의 수요조사 카드가 자동으로 내려갑니다.
            """)
    @ApiResponse(responseCode = "201", description = "수요조사 등록 완료")
    @ApiResponse(responseCode = "400", description = "잘못된 입력 또는 지난 마감일")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "409", description = "이미 다른 등록에 사용한 요청 키 또는 연계 원본을 사용할 수 없음")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<SurveyService.Created> create(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "네트워크 재시도 중 중복 등록을 방지하는 키", example = "survey-moon-rabbit-001")
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody @Valid SurveyRegistration request) {
        return BaseResponse.success(surveys.register(memberId, key, request));
    }

    @Operation(summary = "수요조사 상세 조회", description = "마감된 수요조사는 closed=true로 표시하고 전환된 공동제작이 있으면 링크를 반환합니다.")
    @ApiResponse(responseCode = "200", description = "수요조사 조회 성공")
    @ApiResponse(responseCode = "404", description = "수요조사를 찾을 수 없음")
    @GetMapping("/{surveyId}")
    public BaseResponse<SurveyService.Detail> detail(@Parameter(example = "11") @PathVariable Long surveyId) {
        return BaseResponse.success(surveys.detail(surveyId));
    }
}
