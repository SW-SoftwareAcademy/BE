package com.jogakbo.domain.survey.controller;

import com.jogakbo.domain.survey.dto.SurveyRegistration;
import com.jogakbo.domain.survey.dto.SurveyResponses;
import com.jogakbo.domain.survey.dto.SurveyStudio;
import com.jogakbo.domain.survey.service.SurveyService;
import com.jogakbo.domain.survey.service.SurveyStudioService;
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
    private final SurveyStudioService studio;

    @Operation(summary = "수요조사 열기", description = """
            승인된 작가가 공동제작과 독립적으로 수요조사를 엽니다.
            sourceProposalId를 보내면 본인에게 온 새 굿즈 제안을 발행 성공과 함께 수락합니다.
            마감 시각부터 공동제작 목록의 수요조사 카드가 자동으로 내려갑니다.
            description은 나룻배 카드에 표시할 선택 소개 문구입니다. 미입력 자료는 null을 유지합니다.
            spec은 팬 상세의 예상 사양·배송 국가·배송 안내입니다. 생략하면 null/빈 목록을 반환합니다.
            예상 배송 국가는 실제 공동제작의 배송 국가나 운영 지원 정책을 변경하지 않습니다.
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

    @Operation(summary = "수요조사 상세 조회", description = """
            전체 인원·수량, 예상 단가와 국가별 응답을 조회합니다. 굿즈 제안에서 열렸다면 제안자 닉네임을 반환합니다.
            팬으로 로그인하면 내 응답과 현재 위치 표시를 함께 반환합니다.
            마감된 수요조사는 closed=true로 표시합니다. 전환된 공동제작 링크 또는 진행하지 않기로 한 결과를 반환합니다.
            spec은 작가가 입력한 예상 정보이며 실제 공동제작 배송 지원과 구분합니다.
            """)
    @ApiResponse(responseCode = "200", description = "수요조사 조회 성공")
    @ApiResponse(responseCode = "404", description = "수요조사를 찾을 수 없음")
    @GetMapping("/{surveyId}")
    public BaseResponse<SurveyService.Detail> detail(@Parameter(description = "수요조사 목록 또는 상세 응답의 수요조사 ID", example = "11") @PathVariable Long surveyId,
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(surveys.detail(surveyId, memberId));
    }

    @Operation(summary = "내 수요조사 응답 등록·변경", description = """
            마감 전에 팬 한 명당 한 건의 응답을 저장합니다. 현재 위치는 회원 설정에서 가져옵니다.
            같은 요청을 반복해도 응답이 늘어나지 않으며, 저장 후 합계와 예상 단가를 반환합니다.
            """)
    @ApiResponse(responseCode = "200", description = "응답 저장 완료")
    @ApiResponse(responseCode = "400", description = "잘못된 수량, 1인 제한 초과 또는 현재 위치 미설정")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "팬 권한 필요")
    @ApiResponse(responseCode = "404", description = "수요조사를 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "마감된 수요조사")
    @PutMapping("/{surveyId}/responses/me")
    public BaseResponse<SurveyResponses.Saved> respond(@Parameter(description = "수요조사 목록 또는 상세 응답의 수요조사 ID", example = "11") @PathVariable Long surveyId,
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId, @Valid @RequestBody SurveyResponses.Request request) {
        return BaseResponse.success(surveys.respond(memberId, surveyId, request.quantity()));
    }

    @Operation(summary = "내 수요조사 응답 취소", description = "마감 전에 내 응답을 취소하고 합계와 예상 단가를 반환합니다. 응답이 없어도 성공합니다.")
    @ApiResponse(responseCode = "200", description = "응답 없음 또는 취소 완료")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "팬 권한 필요")
    @ApiResponse(responseCode = "404", description = "수요조사를 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "마감된 수요조사")
    @DeleteMapping("/{surveyId}/responses/me")
    public BaseResponse<SurveyResponses.Removed> removeResponse(@Parameter(description = "수요조사 목록 또는 상세 응답의 수요조사 ID", example = "11") @PathVariable Long surveyId,
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(surveys.removeResponse(memberId, surveyId));
    }

    @Operation(summary = "마감된 수요조사 진행하지 않기", description = """
            승인된 작가가 마감 후 본인 수요조사의 결과를 CANCELLED로 확정합니다.
            기존 응답은 남고, 활성 응답자의 알림함에 결과를 저장합니다.
            같은 버전과 안내 문구로 재요청하면 기존 결과를 반환합니다.
            """)
    @ApiResponse(responseCode = "200", description = "진행 안 함 결과 확정")
    @ApiResponse(responseCode = "400", description = "잘못된 버전 또는 안내 문구")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 수요조사를 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "마감 전, 오래된 버전 또는 이미 다른 결과가 확정됨")
    @PostMapping("/{surveyId}/cancellation")
    public BaseResponse<SurveyStudio.Cancelled> cancel(@Parameter(description = "수요조사 목록 또는 상세 응답의 수요조사 ID", example = "11") @PathVariable Long surveyId,
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId, @Valid @RequestBody SurveyStudio.CancelRequest request) {
        return BaseResponse.success(studio.cancel(memberId, surveyId, request));
    }
}
