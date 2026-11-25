package com.jogakbo.domain.notification.controller;

import com.jogakbo.domain.notification.dto.request.NotificationSettingsRequest;
import com.jogakbo.domain.notification.dto.response.NotificationSettingsResponse;
import com.jogakbo.domain.notification.service.NotificationSettingsService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Notification", description = "알림")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/notifications/settings")
public class NotificationSettingsController {
    private final NotificationSettingsService settings;

    @Operation(summary = "알림 설정 조회", description = "로그인한 팬·작가의 종류별 알림 설정을 반환합니다.")
    @GetMapping
    public BaseResponse<NotificationSettingsResponse> settings(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(settings.get(memberId));
    }

    @Operation(summary = "알림 설정 변경", description = "보낸 항목만 갱신하고 변경 후 전체 알림 설정을 반환합니다.")
    @PatchMapping
    public BaseResponse<NotificationSettingsResponse> updateSettings(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestBody NotificationSettingsRequest request) {
        return BaseResponse.success(settings.update(memberId, request.changes()));
    }
}
