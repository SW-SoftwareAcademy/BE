package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ProjectRegistration;
import com.jogakbo.domain.project.dto.request.ProjectShippingDateUpdate;
import com.jogakbo.domain.project.dto.request.ProjectStatusUpdate;
import com.jogakbo.domain.project.service.ProjectShippingDateService;
import com.jogakbo.domain.project.service.ProjectStudioLifecycle;
import com.jogakbo.domain.project.dto.response.StudioProjectResponse;
import com.jogakbo.domain.project.service.ProjectStudioQuery;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import com.jogakbo.global.common.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/artists/me")
@Tag(name = "ArtistProjectStudio", description = "작가 공동제작 관리")
public class ArtistProjectStudioController {
    private final ProjectStudioQuery studio;
    private final ProjectStudioLifecycle lifecycle;
    private final ProjectShippingDateService shippingDates;

    @Operation(summary = "내 공방 목록 조회", description = """
            승인된 작가의 공동제작을 최근 등록순으로 조회합니다. 제목, 화면 상태, 굿즈 종류로 필터링할 수 있습니다.
            결제완료, 제작중, 제작완료, 발송완료를 화면 상태로 구분합니다.
            열린 수요조사는 ALL과 SURVEY에 포함됩니다. 마감된 수요조사는 SURVEY_CLOSED에서 확인합니다.
            ENDED는 전체 국가 발송 완료(SHIPPED), 실패(FAILED), 내림(TAKEN_DOWN) 공동제작 묶음입니다. 수령 완료만 뜻하지 않습니다.
            수요조사 항목에는 respondentCount와 requestedQuantity를 반환합니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 검색 또는 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @GetMapping("/studio-items")
    public BaseResponse<StudioProjectResponse.Search> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 제목 검색어", example = "달토끼") @RequestParam(defaultValue = "") String keyword,
            @Parameter(description = "스튜디오에 표시되는 공동제작 상태. 여러 개는 OR 조건입니다(쉼표 또는 반복 파라미터). 생략하면 ALL",
                    example = "RECRUITING,PAYMENT")
            @RequestParam(required = false) List<ProjectStudioQuery.State> displayState,
            @Parameter(description = "굿즈 종류. 여러 개는 OR 조건입니다(쉼표 또는 반복 파라미터). 생략하면 전체", example = "KEYRING,STICKER")
            @RequestParam(required = false) List<ProjectRegistration.GoodsType> goodsType,
            @Parameter(description = "LATEST는 최신순. DEADLINE은 지금 보이는 마감(수요조사·모집·결제 마감)이 가까운 순이며 마감이 없거나 지난 항목은 뒤에 최신순으로 둡니다",
                    schema = @Schema(allowableValues = {"LATEST", "DEADLINE"}, defaultValue = "LATEST"))
            @RequestParam(defaultValue = "LATEST") String sort,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(studio.ownList(memberId, keyword, displayState, goodsType, sort, PageQuery.parse(page, size)));
    }

    @Operation(summary = "내 공동제작 관리 상세", description = """
            본인 공동제작의 결제 집계와 나라별 배송 정보, 제작·샘플 완료 상태를 조회합니다.
            상태 변경과 나라별 발송 처리에는 이 응답의 version을 expectedVersion으로 보냅니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 공동제작을 찾을 수 없음")
    @GetMapping("/projects/{projectId}")
    public BaseResponse<StudioProjectResponse.Detail> detail(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 ID", example = "21") @PathVariable Long projectId) {
        return BaseResponse.success(studio.ownDetail(memberId, projectId));
    }

    @Operation(summary = "내 공동제작 상태 변경", description = """
            목표 미달 항목은 기존 기한을 연장하거나 실패를 확정할 수 있습니다.
            결제 마감 뒤에는 COMPLETE_PAYMENT로 목표 미달을 수락하고 미결제·대기 뱃표를 종료할 수 있습니다. 결제 완료로 돈을 받은 것처럼 만들지 않습니다.
            결제 완료 이후에는 START_PRODUCTION으로 제작을 시작하고, 제작 완료 이후 나라별 발송을 처리합니다.
            화면에서 받은 version을 expectedVersion으로 보냅니다.
            """)
    @ApiResponse(responseCode = "200", description = "변경 완료")
    @ApiResponse(responseCode = "400", description = "잘못된 요청 또는 마감 시각")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 공동제작을 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "버전이 달라졌거나 현재 상태에서 실행할 수 없는 동작")
    @PatchMapping("/projects/{projectId}/status")
    public BaseResponse<StudioProjectResponse.Detail> changeStatus(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 ID", example = "21") @PathVariable Long projectId,
            @RequestBody @Valid ProjectStatusUpdate request) {
        lifecycle.change(memberId, projectId, request);
        return BaseResponse.success(studio.ownDetail(memberId, projectId));
    }

    @Operation(summary = "내 공동제작 예상 발송일 변경", description = """
            제작을 시작하기 전(모집 · 결제 · 연장 결정 대기)에 예상 발송일을 바꿉니다. 새 날짜는 오늘과 전체 결제 마감 날짜보다 뒤여야 합니다.
            아직 체인에 등록하지 않은 안전결제에는 새 날짜가 발송 기한이 됩니다.
            체인에 이미 등록한 주문(예치 전 포함)의 발송 기한은 바꿀 수 없습니다. 처음 기한이 지나면 예치 전 뱃표는 안전결제를 할 수 없고, 예치한 구매자는 환불받을 수 있습니다.
            화면에서 받은 version을 expectedVersion으로 보냅니다.
            """)
    @ApiResponse(responseCode = "200", description = "변경 완료")
    @ApiResponse(responseCode = "400", description = "날짜 형식 또는 조건 오류")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 공동제작을 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "버전이 달라졌거나 제작 시작 이후 · 종료된 공동제작")
    @PatchMapping("/projects/{projectId}/shipping-date")
    public BaseResponse<StudioProjectResponse.Detail> changeShippingDate(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 ID", example = "21") @PathVariable Long projectId,
            @RequestBody @Valid ProjectShippingDateUpdate request) {
        shippingDates.change(memberId, projectId, request);
        return BaseResponse.success(studio.ownDetail(memberId, projectId));
    }

    @Operation(summary = "내 공동제작 탑승자 목록", description = """
            본인 공동제작의 탑승자를 결제 상태로 필터링합니다.
            닉네임, 탑승 국가, 수량, 날짜와 상태를 반환합니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 필터 또는 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 공동제작을 찾을 수 없음")
    @GetMapping("/projects/{projectId}/participations")
    public BaseResponse<PageResponse<StudioProjectResponse.Participant>> participants(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 ID", example = "21") @PathVariable Long projectId,
            @Parameter(description = "전체, 결제 대기, 결제 완료 중 선택합니다.", example = "PAID")
            @RequestParam(defaultValue = "ALL") ProjectStudioQuery.PaymentFilter paymentFilter,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(studio.participants(memberId, projectId, paymentFilter, PageQuery.parse(page, size)));
    }
}
