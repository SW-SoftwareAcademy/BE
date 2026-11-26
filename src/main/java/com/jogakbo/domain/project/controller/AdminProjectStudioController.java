package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.response.StudioProjectResponse;
import com.jogakbo.domain.project.service.ProjectStudioQuery;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin")
@Tag(name = "AdminProjectStudio", description = "관리자 공동제작 운영")
public class AdminProjectStudioController {
    private final ProjectStudioQuery studio;

    @Operation(summary = "관리자 공동제작·수요조사 목록 조회", description = """
            제목이나 작가명으로 검색하고 화면 상태별 건수를 확인합니다.
            주의 항목만 보기에서 결제 미달 위험, 모집·결제 실패, 발송 지연 건을 조회합니다.
            수요조사 항목에는 respondentCount와 requestedQuantity를 반환합니다. 마감된 조사는 SURVEY_CLOSED에서 확인합니다.
            기존 counts는 유지합니다. chipCounts는 SURVEY(열린 조사·결과 대기), RECRUITING, PAYMENT, PAYMENT_COMPLETE,
            PRODUCTION(제작 완료 포함), ENDED(끝난 공동제작·결과 처리된 조사)의 겹치지 않는 합을 ALL로 제공합니다. ATTENTION은 별도 참고값입니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 검색 또는 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "관리자 권한 필요")
    @GetMapping("/studio-items")
    public BaseResponse<StudioProjectResponse.Search> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 제목 또는 작가명 검색어", example = "달토끼")
            @RequestParam(defaultValue = "") String keyword,
            @Parameter(description = "스튜디오에 표시되는 공동제작 상태", example = "PRODUCTION")
            @RequestParam(defaultValue = "ALL") ProjectStudioQuery.State displayState,
            @Parameter(description = "주의 항목만 조회할지 선택합니다.",
                    schema = @Schema(type = "boolean", defaultValue = "false"), example = "true")
            @RequestParam(defaultValue = "false") boolean onlyAttention,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(studio.adminList(memberId, keyword, displayState, onlyAttention, PageQuery.parse(page, size)));
    }

    @Operation(summary = "관리자 공동제작 운영 상세",
            description = "공동제작의 결제 수단별 집계, 미결제 탑승자, 나라별 배송 정보와 주의 사유를 조회합니다. allowedActions는 현재 상태와 작가·관리자 공유 알림 제한을 적용합니다. 모집 마감 결정 대기에는 버튼이 없으며 followUpStatus는 최근 작가 운영 알림의 재확인 상태입니다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "관리자 권한 필요")
    @ApiResponse(responseCode = "404", description = "공동제작을 찾을 수 없음")
    @GetMapping("/projects/{projectId}")
    public BaseResponse<StudioProjectResponse.Detail> detail(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 ID", example = "21") @PathVariable Long projectId) {
        return BaseResponse.success(studio.adminDetail(memberId, projectId));
    }
}
