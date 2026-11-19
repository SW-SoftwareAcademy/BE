package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ProjectRegistration;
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
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/artists/me")
@Tag(name = "ArtistProjectStudio", description = "작가 공동제작 관리")
public class ArtistProjectStudioController {
    private final ProjectStudioQuery studio;

    @Operation(summary = "내 공방 목록 조회", description = """
            승인된 작가의 공동제작을 최근 등록순으로 조회합니다. 제목, 화면 상태, 굿즈 종류로 필터링할 수 있습니다.
            결제가 끝나고 제작 시작 소식을 올리기 전인 공동제작은 PAYMENT_COMPLETE로 표시합니다.
            현재 목록에 수요조사는 포함되지 않습니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 검색 또는 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @GetMapping("/studio-items")
    public BaseResponse<StudioProjectResponse.Search> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공동제작 제목 검색어", example = "달토끼") @RequestParam(defaultValue = "") String keyword,
            @Parameter(description = "스튜디오에 표시되는 공동제작 상태", example = "PAYMENT_COMPLETE")
            @RequestParam(defaultValue = "ALL") ProjectStudioQuery.State displayState,
            @Parameter(description = "굿즈 종류", example = "KEYRING")
            @RequestParam(required = false) ProjectRegistration.GoodsType goodsType,
            @Parameter(schema = @Schema(allowableValues = {"LATEST"}, defaultValue = "LATEST"))
            @RequestParam(defaultValue = "LATEST") String sort,
            @Parameter(schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(studio.ownList(memberId, keyword, displayState, goodsType, sort, PageQuery.parse(page, size)));
    }

    @Operation(summary = "내 공동제작 관리 상세", description = """
            본인 공동제작의 결제 집계와 나라별 배송 정보, 제작·샘플 완료 상태를 조회합니다.
            나라별 발송 처리에는 이 응답의 version을 expectedVersion으로 보냅니다.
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
            @Parameter(schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(studio.participants(memberId, projectId, paymentFilter, PageQuery.parse(page, size)));
    }
}
