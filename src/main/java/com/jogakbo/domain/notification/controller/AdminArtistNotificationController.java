package com.jogakbo.domain.notification.controller;

import com.jogakbo.domain.notification.dto.request.ArtistOperationNoticeRequest;
import com.jogakbo.domain.notification.dto.response.ArtistOperationNoticeResponse;
import com.jogakbo.domain.notification.service.ArtistOperationNoticeService;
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
@RequestMapping("/api/v1/admin/projects")
@Tag(name = "AdminProjectOperations", description = "활성 관리자 전용 공동제작 조치 (Figma E2·F2·F2a·F3)")
@ApiResponse(responseCode = "401", description = "AUTH401: 인증 필요")
@ApiResponse(responseCode = "403", description = "AUTH403: 활성 관리자 권한 필요")
@ApiResponse(responseCode = "400", description = "GLOBAL400 / GLOBAL400_01: 입력 오류")
public class AdminArtistNotificationController {
    private final ArtistOperationNoticeService notices;

    @Operation(summary = "작가에게 운영 알림 보내기 (B13)", description = """
            공동제작의 작가에게 발송 지연·결제 미달·직접 쓰기 알림을 앱 알림함과 이메일로 보냅니다. 수신 작가는 서버가 정합니다.
            관리자 공동제작 상세(B12)의 version을 expectedVersion으로 보내며, 내려간 공동제작·정지/탈퇴 작가·버전 불일치는 409입니다.
            발송 지연·결제 미달은 48시간 뒤 재확인 시각(followUpDueAt)을 남깁니다. followUpStatus는 조회 시점의 공동제작 상태로 계산하며
            발송 지연은 제작 중을 벗어나면, 결제 미달은 결제 모집이 끝나면 RESOLVED입니다(작가 답장 전용 API는 만들지 않음).
            이메일은 커밋 뒤 발송하고 실패하면 기록해 최대3회 다시 보냅니다. 보낸 내용·대상·시각은 처리 기록에 남습니다.
            같은 Idempotency-Key·같은 요청은 처음 결과를 다시 돌려주고, 키를 다른 요청에 쓰면 409입니다. 키 없이 보내면 매번 새로 보냅니다.
            """)
    @ApiResponse(responseCode = "404", description = "NOTIFICATION404_50: 공동제작 없음")
    @ApiResponse(responseCode = "409", description = "NOTIFICATION409_50: 버전·상태 충돌, 수신 불가 작가, 키 재사용")
    @PostMapping("/{projectId}/artist-notifications")
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<ArtistOperationNoticeResponse> send(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable Long projectId, @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody ArtistOperationNoticeRequest request) {
        return BaseResponse.success(notices.send(adminId, projectId, request, key));
    }
}
