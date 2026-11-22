package com.jogakbo.domain.participation.controller;

import com.jogakbo.domain.participation.dto.request.BoardingRequest;
import com.jogakbo.domain.participation.dto.response.BoardingQuote;
import com.jogakbo.domain.participation.dto.response.BoardingResponse;
import com.jogakbo.domain.participation.service.BoardingService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
@Tag(name = "Boarding", description = "탑승")
@RequiredArgsConstructor
public class BoardingController {
    private final BoardingService boarding;

    @Operation(summary = "탑승 예상 금액 조회", description = "현재 위치와 신청 수량으로 원화 예상 금액과 대기 정보를 계산합니다.")
    @GetMapping("/quote")
    public BaseResponse<BoardingQuote> quote(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 목록 또는 상세 응답의 공동제작 ID", schema = @Schema(type = "integer", format = "int64")) @PathVariable String projectId,
            @Parameter(description = "구매하려는 상품 수량", schema = @Schema(type = "integer", minimum = "1")) @RequestParam String quantity) {
        return BaseResponse.success(boarding.quote(memberId, positiveId("projectId", projectId),
                (int) positiveNumber("quantity", quantity, Integer.MAX_VALUE)));
    }

    @Operation(summary = "탑승하기", description = """
            `projectId`는 공동제작 목록 또는 상세에서 받은 공동제작 ID입니다. 본문에는 신청 수량과 결제 방식을 넣으세요.
            카드 단건 결제를 선택하면 `quantity`와 `paymentMethodType: CARD`를 보냅니다. 결제가 열리면 탑승 응답의
            `data.participationId`로 뱃표 카드 결제를 요청하세요.

            모집 마감 전에는 목표 금액을 넘어도 탑승하며, 결제가 열린 뒤에는 국가별 대기 순번을 발급합니다.
            """,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = BoardingRequest.class),
                            examples = {
                                    @ExampleObject(name = "CARD", summary = "카드", description = "탑승 시 카드 결제 방식을 선택합니다. 결제가 열리면 뱃표에서 결제합니다.",
                                            value = """
                                                    {"quantity": 2, "paymentMethodType": "CARD"}
                                                    """),
                                    @ExampleObject(name = "USDC", summary = "USDC 지갑", description = "본인의 USDC 지갑을 사용합니다.",
                                            value = """
                                                    {"quantity": 2, "paymentMethodType": "USDC"}
                                                    """)
                            })))
    @PostMapping("/participations")
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<BoardingResponse> board(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 목록 또는 상세 응답의 공동제작 ID",
                    schema = @Schema(type = "integer", format = "int64", minimum = "1"), example = "12") @PathVariable String projectId,
            @Valid @RequestBody BoardingRequest request) {
        return BaseResponse.success(boarding.board(memberId, positiveId("projectId", projectId), request));
    }

    static long positiveId(String name, String value) {
        return positiveNumber(name, value, Long.MAX_VALUE);
    }

    private static long positiveNumber(String name, String value, long max) {
        try {
            long parsed = Long.parseLong(value);
            if (parsed > 0 && parsed <= max) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
            // Invalid numeric formats use the same error as out-of-range input.
        }
        throw new InvalidInputException(name + ": 올바른 양의 정수를 입력해 주세요.");
    }
}
