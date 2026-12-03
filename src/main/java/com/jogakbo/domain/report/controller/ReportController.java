package com.jogakbo.domain.report.controller;

import com.jogakbo.domain.report.dto.request.ReportRequests;
import com.jogakbo.domain.report.dto.response.ReportResponses;
import com.jogakbo.domain.report.service.ReportService;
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
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports", description = "사용자 신고 접수")
public class ReportController {
    private final ReportService reports;

    @Operation(summary = "공동제작 신고", description = """
            활성 USER(FAN·ARTIST)만 PROJECT를 신고합니다. 다섯 사유 중 하나를 선택하며 detail은 선택·최대500자입니다.
            같은 회원·대상의 검토 중인 신고는 중복 접수하지 않습니다. 처리 후 다시 접수할 수 있습니다.
            신고자·접수 원문은 작가에게 공개하지 않습니다. 처리 결과는 REPORT_RESULT 인앱 알림으로 전달합니다.
            """)
    @ApiResponse(responseCode = "201", description = "신고 접수 성공")
    @ApiResponse(responseCode = "400", description = "GLOBAL400 / GLOBAL400_01: 대상·사유·본문 오류")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "활성 USER 권한 필요")
    @ApiResponse(responseCode = "404", description = "PROJECT404_01: 공동제작 없음")
    @ApiResponse(responseCode = "409", description = "REPORT409_01: 이미 검토 중인 내 신고")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<ReportResponses.Received> submit(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
                                                       @Valid @RequestBody ReportRequests.Submit request) {
        return BaseResponse.success(reports.submit(memberId, request));
    }
}
