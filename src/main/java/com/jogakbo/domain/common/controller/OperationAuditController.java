package com.jogakbo.domain.common.controller;

import com.jogakbo.domain.common.dto.request.AuditLogQuery;
import com.jogakbo.domain.common.dto.response.AuditLogResponses;
import com.jogakbo.domain.common.service.OperationAuditQueryService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.InvalidInputException;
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
@RequestMapping("/api/v1/admin/audit-logs")
@Tag(name = "AdminAuditLogs", description = "관리자 처리 기록 조회")
public class OperationAuditController {
    private final OperationAuditQueryService logs;

    @Operation(summary = "관리자 처리 기록 목록", description = """
            활성 관리자만 조회합니다. 기본 기간은 서울 날짜 기준 오늘을 포함한 최근 7일입니다.
            from/to는 양 끝 날짜를 포함하며 시각·ID 내림차순입니다. keyword는 대상 제목·처리 당시 관리자 이름의 부분 검색입니다.
            현재 배송비·배송 국가 설정 변경부터 기록합니다. 과거 조치 이력을 임의 생성하지 않으며 다른 도메인의 기록 입력은 후속 연동입니다.
            결과가 없으면 빈 content와 pageInfo를 반환합니다. 기록 수정·삭제 API는 제공하지 않습니다.
            """)
    @ApiResponse(responseCode = "200", description = "처리 기록 목록")
    @ApiResponse(responseCode = "400", description = "GLOBAL400: 날짜·분류·페이지·검색어 오류")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "활성 관리자 권한 필요")
    @GetMapping(produces = "application/json")
    public BaseResponse<PageResponse<AuditLogResponses.Item>> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @Parameter(description = "대상 제목 또는 처리 당시 관리자 이름. 최대100자") @RequestParam(required = false) String keyword,
            @Parameter(description = "기록 분류. 생략/ALL은 전체", schema = @Schema(allowableValues = {"ALL", "APPLICATION", "CHANGE_REQUEST", "REPORT", "PROJECT", "PAYMENT", "SETTLEMENT", "MEMBER", "SUPPORT", "SETTINGS"}))
            @RequestParam(required = false) String category,
            @Parameter(description = "시작일 포함(ISO 날짜)", example = "2026-11-18") @RequestParam(required = false) String from,
            @Parameter(description = "종료일 포함(ISO 날짜)", example = "2026-11-24") @RequestParam(required = false) String to,
            @Parameter(description = "0부터 시작하는 페이지") @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "페이지 크기1~100") @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(logs.list(adminId, AuditLogQuery.parse(category, keyword, from, to, page, size)));
    }

    @Operation(summary = "관리자 처리 기록 상세", description = """
            설정 변경 당시 관리자 ID·전후 스냅샷을 조회합니다. 비밀번호·토큰·계좌 정보는 기록하지 않습니다.
            사유 입력이 없는 설정 변경은 reason=null, 알림 대상은0, 관련 환불 작업은 null입니다.
            기록 조회는 원래 프로젝트·결제·설정을 변경하지 않습니다. 환불 완료 여부를 감사 요약으로 판단하지 않습니다.
            """)
    @ApiResponse(responseCode = "200", description = "처리 기록 상세")
    @ApiResponse(responseCode = "400", description = "GLOBAL400: 잘못된 ID")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "활성 관리자 권한 필요")
    @ApiResponse(responseCode = "404", description = "OPERATION404_50: 없는 처리 기록")
    @GetMapping(value = "/{auditLogId}", produces = "application/json")
    public BaseResponse<AuditLogResponses.Detail> detail(
            @Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @Parameter(description = "조회할 양의 정수 처리 기록 ID", example = "901") @PathVariable String auditLogId) {
        try {
            if (!auditLogId.matches("[1-9][0-9]*")) throw new NumberFormatException();
            return BaseResponse.success(logs.detail(adminId, Long.parseLong(auditLogId)));
        } catch (NumberFormatException exception) {
            throw new InvalidInputException("auditLogId: 양의 정수 ID를 입력해 주세요.");
        }
    }
}
