package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ProjectRegistration;
import com.jogakbo.domain.project.dto.response.ProjectRegistered;
import com.jogakbo.domain.project.service.ProjectRegistrationService;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/projects")
@Tag(name = "Project", description = "공동제작")
@RequiredArgsConstructor
public class ProjectRegistrationController {
    private final ProjectRegistrationService registrations;

    @Operation(summary = "공동제작 등록", description = """
            승인된 작가가 공동제작을 모집 중 상태로 등록합니다.
            본인이 올린 PROJECT_IMAGE 파일 ID와 배송비 정책이 설정된 국가를 입력합니다.
            목표 금액은 모든 국가의 상품대금 합계이며 배송비와 세금은 제외합니다.
            모집 마감은 날짜의 23:59:59입니다. paymentDeadline을 생략하면 모집 마감 후 48시간까지 결제할 수 있습니다.
            expectedShippingDate는 예상 발송 시작일이며 결제 마감 날짜보다 뒤여야 합니다. USDC 안전결제를 받으려면 보내야 합니다.
            본인의 마감된 수요조사나 새 굿즈 제안을 연결할 수 있습니다.
            제안에서 열린 수요조사를 전환하면 원본 제안에 공동제작 결과도 연결합니다.
            같은 Idempotency-Key와 본문을 다시 보내면 처음 등록한 결과를 반환합니다.
            expectedOperationPolicyVersion에 국가 조회의 registrationPolicy.version을 보내면 배송 정책 변경 시409 OPERATION409_51입니다.
            등록과 관리자 설정 변경은 같은 정책 잠금으로 순서를 정하며, 비활성 배송국은 신규 등록에서 거부합니다.
            """,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProjectRegistration.class),
                            examples = @ExampleObject(name = "directRegistration", summary = "공동제작 직접 등록",
                                    description = "imageFileIds는 본인 파일 ID로, fundingEndDate는 미래 날짜로 바꿔 주세요.",
                                    value = """
                                            {
                                              "title": "달토끼 아크릴 키링",
                                              "goodsType": "KEYRING",
                                              "imageFileIds": [41],
                                              "unitPrice": 12000,
                                              "goalAmount": 360000,
                                              "maxQuantityPerPerson": 5,
                                              "fundingEndDate": "2026-12-31",
                                              "paymentDeadline": "2027-01-02T20:00:00",
                                              "expectedShippingDate": "2027-02-15",
                                              "shipCountryCodes": ["JP"],
                                              "goodsInfo": {"size": "5 × 7cm", "material": "아크릴", "composition": "키링 1개"},
                                              "kStory": "달토끼 설화에서 온 키링이에요."
                                            }
                                            """))))
    @ApiResponse(responseCode = "201", description = "공동제작 등록 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 등록 값 또는 배송비 정책이 없는 국가")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 공동제작 이미지를 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "같은 재시도 키에 다른 요청이 저장됐거나 원본 연결을 사용할 수 없음")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<ProjectRegistered> register(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "등록 요청을 재시도할 때 같은 키를 보냅니다.", example = "project-registration-001")
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody ProjectRegistration input) {
        return BaseResponse.success(registrations.register(memberId, key, input));
    }
}
