package com.jogakbo.domain.report.controller;

import com.jogakbo.domain.report.dto.request.ReportRequests;
import com.jogakbo.domain.report.dto.response.ReportResponses;
import com.jogakbo.domain.report.entity.*;
import com.jogakbo.domain.report.service.*;
import com.jogakbo.global.common.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/reports")
@Tag(name = "AdminReports", description = "활성 관리자 전용 신고 검토·처리")
@ApiResponse(responseCode = "401", description = "인증 필요")
@ApiResponse(responseCode = "403", description = "활성 관리자 권한 필요")
@ApiResponse(responseCode = "400", description = "GLOBAL400 / GLOBAL400_01: 입력 오류")
public class AdminReportController {
    private final ReportQueryService query;
    private final ReportService reports;

    @Operation(summary = "신고 대상별 목록", description = """
            신고를 대상별로 묶고 가장 오래된 신고·대상 ID 오름차순으로 반환합니다. 기본 RECEIVED, page0,size20(최대100).
            keyword는 굿즈 제목·작가명 부분 검색입니다. counts는 같은 검색어·상태의 전체/종류별 대상 수이며 선택 탭은 적용하지 않습니다.
            결과가 없으면 빈 content입니다. POST/REVIEW의 사용자 신고 접수 API는 이 작업에 포함하지 않습니다.
            """)
    @ApiResponse(responseCode = "200", description = "요청 성공", useReturnTypeSchema = true)
    @GetMapping
    public BaseResponse<ReportResponses.Search> list(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @Parameter(description="대상 종류 여러 값은 쉼표 또는 반복 파라미터로 전달(OR)") @RequestParam(required = false) java.util.List<ReportTargetType> targetType, @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "RECEIVED") Report.Status status,
            @RequestParam(defaultValue = "0") String page, @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(query.searchTypes(adminId, targetType, keyword, status, PageQuery.parse(page, size)));
    }

    @Operation(summary = "신고 대상·접수 내용 상세", description = """
            접수 원문·신고자 표시명은 관리자에게만 제공합니다. 처리된 신고도 status와 함께 보존합니다.
            target은 원문·작성자·현재상태를, artist는 경고 횟수·이력을 제공합니다. allowedActions는 현재 대상·상태별 버튼입니다.
            version은 신고 집계 버전입니다. 새 신고·처리 시 바뀌며 처리 요청 expectedVersion으로 전달합니다.
            """)
    @ApiResponse(responseCode = "404", description = "REPORT404_50: 신고 대상 없음")
    @ApiResponse(responseCode = "200", description = "요청 성공", useReturnTypeSchema = true)
    @GetMapping("/{targetType}/{targetId}")
    public BaseResponse<ReportResponses.Detail> detail(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable ReportTargetType targetType, @PathVariable Long targetId) {
        return BaseResponse.success(query.detail(adminId, targetType, targetId));
    }

    @Operation(summary = "신고 처리", description = """
            동일 대상의 RECEIVED 신고 ID와 조회한 expectedVersion이 필요합니다. WARN_ARTIST·TAKE_DOWN_PROJECT는 사유 필수입니다.
            NO_ISSUE는 신고만 닫습니다. HIDE_CONTENT는 POST/REVIEW 원문을 보존하고 공개 조회에서 숨깁니다.
            경고3회 및 직접 인증 해제는 작가모드를 차단하고 RECRUITING/PAYMENT/PRODUCTION 공동제작을 내립니다.
            내림 시 알림·감사·POLICY_PENDING 환불 작업을 원자적으로 기록합니다. 환불 대상 정책 미정으로 실제 환불은 실행하지 않습니다.
            같은 관리자·동일 요청은 같은 결과를 재사용합니다. Idempotency-Key 재사용 시 요청이 다르면409입니다.
            동일 요청을 새 키로 재시도해도 그 키는 기존 결과에 연결하며, 이후 다른 요청에 재사용할 수 없습니다.
            알림은 같은 트랜잭션에 저장하며 외부 푸시 실패가 신고 조치를 다시 실행하지 않습니다.
            """)
    @ApiResponse(responseCode = "404", description = "REPORT404_50: 신고 대상 없음")
    @ApiResponse(responseCode = "409", description = "REPORT409_50: 버전·상태·신고 ID·중복키 충돌")
    @ApiResponse(responseCode = "200", description = "요청 성공", useReturnTypeSchema = true)
    @PostMapping("/{targetType}/{targetId}/resolution")
    public BaseResponse<ReportResponses.Resolved> resolve(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable ReportTargetType targetType, @PathVariable Long targetId,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody ReportRequests.Resolution request) {
        return BaseResponse.success(reports.resolve(adminId, targetType, targetId, request, key));
    }
}
