package com.jogakbo.domain.notification.controller;

import com.jogakbo.domain.notification.dto.request.PushDeviceRequest;
import com.jogakbo.domain.notification.service.PushDeviceService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Notification", description = "알림")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/notifications/devices")
public class PushDeviceController {
    private final PushDeviceService devices;

    @Operation(summary = "푸시 토큰 등록", description = """
            활성 팬·작가의 로그인 세션당 FCM 토큰을 한 건 등록합니다. 같은 세션에서 재등록하면 토큰을 갱신합니다.
            같은 토큰이 다른 계정에 등록돼 있으면 현재 로그인한 계정으로 옮깁니다.
            """)
    @ApiResponse(responseCode = "200", description = "등록 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 기기 정보")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "활성 사용자 계정 필요")
    @PutMapping
    public BaseResponse<Void> register(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(hidden = true) @CurrentSecurityContext(expression = "authentication.details") String sessionId,
            @Valid @RequestBody PushDeviceRequest request) {
        devices.register(memberId, sessionId, request);
        return BaseResponse.success(null);
    }
}
