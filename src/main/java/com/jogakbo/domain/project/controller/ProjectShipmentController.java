package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ProjectShipmentRequest;
import com.jogakbo.domain.project.service.ProjectShipmentService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects/{projectId}/countries/{countryCode}/shipment")
@Tag(name = "ArtistProjectStudio", description = "작가 공동제작 관리")
public class ProjectShipmentController {
    private final ProjectShipmentService shipments;

    @Operation(summary = "나라별 발송 완료 처리", description = """
            본인 공동제작의 샘플 사진 등록과 제작 완료 처리 후 해당 국가의 결제된 뱃표를 발송 완료 처리합니다.
            국가 물류센터까지의 국제 발송이며 현지 집 배송 완료를 의미하지 않습니다.
            운송장 정보가 팬의 뱃표에 표시되고 해당 탑승자에게 알림을 보냅니다.
            결제된 발송 대상이 있는 모든 국가를 처리하면 공동제작도 발송 완료로 바뀝니다.
            같은 Idempotency-Key로 같은 발송 정보를 다시 보내면 처음 처리한 결과를 반환합니다.
            링크 생략 시 EMS 13자리 번호는 조회 응답에서 공식 링크를 자동 생성하며 다른 업체는 null입니다.
            실제 배송 이벤트 수집·운송장 정정·자동 수령은 수행하지 않습니다.
            """,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProjectShipmentRequest.class),
                            examples = {
                                    @ExampleObject(name = "trackingNumber", summary = "운송장 번호만 등록", value = """
                                            {"carrier": "EMS", "trackingNumber": "EG12345678JP", "expectedVersion": 3}
                                            """),
                                    @ExampleObject(name = "trackingUrl", summary = "배송 조회 링크도 등록", value = """
                                            {"carrier": "EMS", "trackingNumber": "EG12345678JP",
                                             "trackingUrl": "https://example.com/tracking", "expectedVersion": 3}
                                            """)
                            })))
    @ApiResponse(responseCode = "200", description = "나라별 발송 완료")
    @ApiResponse(responseCode = "400", description = "잘못된 운송장 정보 또는 재시도 키")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 공동제작 또는 발송 국가를 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "발송 조건이나 버전이 맞지 않거나 이미 처리된 운송장 정보와 다름")
    @PostMapping
    public BaseResponse<ProjectShipmentService.Result> ship(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 ID", example = "21") @PathVariable Long projectId,
            @Parameter(description = "공동제작에 등록된 발송 국가",
                    schema = @Schema(allowableValues = {"JP", "US", "PH"}), example = "JP")
            @PathVariable String countryCode,
            @Parameter(description = "같은 국가의 발송을 재시도할 때 같은 키를 보냅니다.", example = "project-21-shipment-jp")
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody ProjectShipmentRequest input) {
        return BaseResponse.success(shipments.ship(memberId, projectId, countryCode, key, input));
    }
}
