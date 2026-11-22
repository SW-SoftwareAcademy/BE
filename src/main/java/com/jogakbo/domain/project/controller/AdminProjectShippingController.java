package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ShippingPolicyUpdate;
import com.jogakbo.domain.project.service.ProjectShippingPolicies;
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
@RequestMapping("/api/v1/admin/operation-settings")
@Tag(name = "AdminOperationSettings", description = "관리자 운영 설정")
public class AdminProjectShippingController {
    private final ProjectShippingPolicies policies;

    @Operation(summary = "운영 배송비 설정 조회", description = """
            새 공동제작에 적용할 나라별 묶음 배송비와 정책 버전을 조회합니다.
            배송비를 수정할 때 이 응답의 version을 expectedVersion으로 보냅니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "관리자 권한 필요")
    @GetMapping
    public BaseResponse<ProjectShippingPolicies.View> view(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId) {
        return BaseResponse.success(policies.view(adminId));
    }

    @Operation(summary = "나라별 묶음 배송비 설정 저장", description = """
            요청에 포함된 나라의 배송비 구간을 저장합니다.
            첫 구간의 시작 수량은 1이며, 수량은 오름차순이고 개당 배송비는 앞 구간과 같거나 낮아야 합니다.
            새 정책 버전은 이후 등록하는 공동제작에 적용합니다.
            """,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ShippingPolicyUpdate.class),
                            examples = @ExampleObject(name = "updateJapan", summary = "일본 묶음 배송비 설정",
                                    description = "expectedVersion을 운영 배송비 설정에서 조회한 버전으로 바꿔 주세요.",
                                    value = """
                                            {
                                              "expectedVersion": 0,
                                              "countries": [{"countryCode": "JP", "tiers": [
                                                {"fromQuantity": 1, "feePerUnit": 3000},
                                                {"fromQuantity": 10, "feePerUnit": 2500}
                                              ]}]
                                            }
                                            """))))
    @ApiResponse(responseCode = "200", description = "새 배송비 정책 버전 저장 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 국가 또는 배송비 구간")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "관리자 권한 필요")
    @ApiResponse(responseCode = "409", description = "배송비 정책 버전이 변경됨")
    @PatchMapping("/shipping")
    public BaseResponse<ProjectShippingPolicies.Saved> update(
            @Parameter(hidden = true) @AuthenticationPrincipal Long adminId, @Valid @RequestBody ShippingPolicyUpdate input) {
        return BaseResponse.success(policies.update(adminId, input));
    }
}
