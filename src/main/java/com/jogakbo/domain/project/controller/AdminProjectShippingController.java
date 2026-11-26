package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ShippingPolicyUpdate;
import com.jogakbo.domain.project.dto.request.CountrySupportUpdate;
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

    @Operation(summary = "운영 설정 조회", description = """
            새 공동제작에 적용할 나라별 묶음 배송비와 같은 정책 버전의 지원 국가, 현재 결제 정책을 조회합니다.
            배송비를 수정할 때 이 응답의 version을 expectedVersion으로 보냅니다.
            countries의 displayCurrency는 국가 메타데이터이며 회원의 표시 통화 허용값이나 실제 승인 통화를 바꾸지 않습니다.
            확정된 개인 결제 기간은 paymentWindowHours=24, 프로젝트 기본 전체 기간은 projectPaymentWindowHours=48입니다.
            수수료율은 0.10, 카드 정산 기한은 전체 국가 발송 완료일부터 3일, 결제 다시 알림 간격은 12시간입니다.
            dutiesTaxRate는 운영자가 저장한 나라별 세율이며 미설정이면 null입니다. 국내 배송비·자동결제 재시도·USDC 정산·네트워크는 null입니다.
            조회는 값을 변경하지 않으며 수수료·결제 정책 변경 API는 제공하지 않습니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "관리자 권한 필요")
    @GetMapping
    public BaseResponse<ProjectShippingPolicies.View> view(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId) {
        return BaseResponse.success(policies.view(adminId));
    }

    @Operation(summary = "나라별 묶음 배송비 설정 저장", description = """
            요청에 포함된 나라의 배송비 구간과 선택한 dutiesTaxRate(관세·세금 비율)를 저장합니다.
            첫 구간의 시작 수량은 1이며, 수량은 오름차순이고 개당 배송비는 앞 구간과 같거나 낮아야 합니다.
            새 정책 버전은 이후 등록하는 공동제작에 적용합니다.
            dutiesTaxRate는 0~1, 소수 4자리까지입니다. 생략 또는 null은 기존 값을 유지하며 0은 명시적 0%입니다.
            기존 공동제작·결제 금액은 바꾸지 않고 면세 기준 규칙은 추가하지 않습니다.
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

    @Operation(summary = "신규 공동제작 배송 국가 사용 여부 변경", description = """
            운영 설정의 version을 expectedVersion으로 보냅니다. JP/US/PH만 변경할 수 있습니다.
            KR은 거주국 목록에 유지되며 신규 배송 대상이 아닙니다. CN/TH는 운영 미지원으로 변경할 수 없습니다.
            변경은 새 정책 버전을 만들며 이후 공동제작 등록에만 적용됩니다. 기존 배·뱃표·회원 국가·결제는 보존합니다.
            배송비 수정과 국가 토글은 같은 버전을 사용합니다. 같은 값이면 현재 버전을 반환하고 기록을 중복 생성하지 않습니다.
            국가를 켜도 배송비 설정이 없으면 공개 shippingSupported는 false입니다. 변경 전후 값은 관리자 처리 기록에 남습니다.
            """)
    @ApiResponse(responseCode = "200", description = "국가 지원 설정 저장 또는 동일 값 유지")
    @ApiResponse(responseCode = "400", description = "잘못된 국가 코드·본문·버전")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "활성 관리자 권한 필요")
    @ApiResponse(responseCode = "404", description = "OPERATION404_50: 없는 운영 국가")
    @ApiResponse(responseCode = "409", description = "OPERATION409_50: 버전 변경 또는 토글 불가 국가")
    @PatchMapping("/countries/{countryCode}")
    public BaseResponse<ProjectShippingPolicies.CountrySupportSaved> country(
            @Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @Parameter(description = "지원 여부를 바꿀 대문자 국가 코드", example = "JP") @PathVariable String countryCode,
            @Valid @RequestBody CountrySupportUpdate input) {
        return BaseResponse.success(policies.updateCountry(adminId, countryCode, input));
    }
}
