package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.PaymentReminderRequest;
import com.jogakbo.domain.project.service.PaymentReminderService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.validation.annotation.Validated;

@RestController @RequiredArgsConstructor @Validated
@Tag(name = "PaymentReminder", description = "작가·관리자 공통 결제 알림")
public class PaymentReminderController {
    private final PaymentReminderService service;
    @PostMapping("/api/v1/projects/{projectId}/payment-reminders")
    @Operation(summary = "미결제 탑승자에게 다시 알리기", description = "본인 승인 작가와 관리자만 호출할 수 있습니다. 관리자 웹도 이 공통 경로를 사용하며 participationIds로 특정 뱃표를 선택하거나 생략해 전체 미결제자에게 알립니다. expectedVersion은 공동제작 상세의 version입니다. 프로젝트별 12시간 제한을 작가·관리자가 공유하며 결제는 실행하지 않습니다. 대상 0명은 쿨다운을 소비하지 않습니다.")
    public BaseResponse<PaymentReminderService.Result> send(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @PathVariable @Positive Long projectId, @RequestHeader(value="Idempotency-Key", required=false) String key,
            @Valid @RequestBody PaymentReminderRequest input) {
        return BaseResponse.success(service.send(memberId, projectId, key, input));
    }
}
