package com.jogakbo.domain.notification.controller;

import com.jogakbo.domain.notification.dto.request.NotificationReadRequest;
import com.jogakbo.domain.notification.dto.response.NotificationListResponse;
import com.jogakbo.domain.notification.dto.response.NotificationReadResponse;
import com.jogakbo.domain.notification.service.NotificationInboxService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Notification", description = "알림")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationInboxService inbox;

    @Operation(summary = "알림 목록 조회",
            description = """
                    내 알림을 최신순으로 조회합니다. unreadCount는 조회 페이지와 관계없이 내 전체 미읽음 수입니다.
                    수신 설정은 푸시 전달 여부에만 적용되며 저장된 알림은 설정을 꺼도 목록에 남습니다.
                    현재 기간 만료 필터·자동 삭제는 구현되어 있지 않으며 보관 기간 정책은 미확정입니다.
                    나라별 발송 완료 알림은 ARTIST_UPDATE(target.type=PARTICIPATION)입니다.
                    출항 자체(제작 시작/제작 완료)의 별도 알림 발행은 현재 구현되어 있지 않습니다.
                    """)
    @GetMapping
    public BaseResponse<NotificationListResponse> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(example = "0", description = "0부터 시작하는 페이지 번호",
                    schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(example = "20", description = "한 페이지 크기 (1~50)",
                    schema = @Schema(type = "integer", minimum = "1", maximum = "50", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(inbox.list(memberId, PageQuery.parse(page, size, 50)));
    }

    @Operation(summary = "알림 읽음 처리",
            description = "지정한 내 알림을 읽음으로 표시합니다. all이 true면 내 알림을 모두 읽고 남은 미읽음 수를 반환합니다.")
    @PatchMapping("/read")
    public BaseResponse<NotificationReadResponse> read(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestBody NotificationReadRequest request) {
        return BaseResponse.success(inbox.markRead(memberId, request.selection()));
    }
}
