package com.jogakbo.domain.participation.controller;

import com.jogakbo.domain.participation.dto.response.TicketCancellation;
import com.jogakbo.domain.participation.service.TicketLifecycleService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.jogakbo.domain.participation.controller.BoardingController.positiveId;

@RestController
@RequestMapping("/api/v1/participations")
@Tag(name = "뱃표")
@RequiredArgsConstructor
public class TicketController {
    private final TicketLifecycleService lifecycle;

    @Operation(summary = "탑승 취소", description = "결제 전의 탑승 또는 대기를 취소합니다.")
    @DeleteMapping("/{participationId}")
    public BaseResponse<TicketCancellation> cancel(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(schema = @Schema(type = "integer", format = "int64")) @PathVariable String participationId) {
        return BaseResponse.success(lifecycle.cancel(memberId, positiveId("participationId", participationId)));
    }
}
