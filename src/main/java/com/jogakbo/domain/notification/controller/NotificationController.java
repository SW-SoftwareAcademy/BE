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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.http.ResponseEntity;
import com.jogakbo.global.exception.InvalidInputException;

@Tag(name = "Notification", description = "알림")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationInboxService inbox;

    @Operation(summary = "알림 목록 조회",
            description = """
                    최근 90일 이내 생성되고 삭제하지 않은 내 알림을 최신순으로 조회합니다.
                    unreadCount와 페이지 총 개수에도 같은 조건을 적용합니다. 90일 경과 시 자동으로 목록에서 제외하며 원본은 물리 삭제하지 않습니다.
                    수신 설정은 푸시 전달 여부에만 적용되며 저장된 알림은 설정을 꺼도 목록에 남습니다.
                    나라별 발송 완료 알림은 ARTIST_UPDATE(target.type=PARTICIPATION)입니다.
                    출항(제작 완료, departedAt 기록) 알림은 PROJECT_DEPARTED(target.type=PARTICIPATION)입니다.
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
            description = "현재 알림함에 표시되는 내 알림을 읽음으로 표시합니다. all이 true면 표시 대상 전체를 읽고 남은 미읽음 수를 반환합니다. 삭제·90일 경과 알림은 제외합니다.")
    @PatchMapping("/read")
    public BaseResponse<NotificationReadResponse> read(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @RequestBody NotificationReadRequest request) {
        return BaseResponse.success(inbox.markRead(memberId, request.selection()));
    }

    @Operation(summary = "내 알림 전체 삭제", description = "내 알림을 목록에서 숨깁니다. 원본은 물리 삭제하지 않으며 반복 요청도 204입니다.")
    @DeleteMapping
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "내 알림 전체 숨김 완료")
    public ResponseEntity<Void> deleteAll(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        inbox.delete(memberId, null);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "내 알림 삭제", description = "본인 알림만 숨깁니다. 이미 삭제되었거나 존재하지 않거나 타인 소유인 ID도 204이며 타인 데이터는 변경하지 않습니다.")
    @DeleteMapping("/{notificationId}")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "알림 숨김 완료")
    public ResponseEntity<Void> delete(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
                                       @PathVariable String notificationId) {
        long id;
        try { id = Long.parseLong(notificationId); }
        catch (NumberFormatException exception) { throw new InvalidInputException("notificationId: 양의 정수 ID를 입력해 주세요."); }
        if (id <= 0) throw new InvalidInputException("notificationId: 양의 정수 ID를 입력해 주세요.");
        inbox.delete(memberId, id);
        return ResponseEntity.noContent().build();
    }
}
