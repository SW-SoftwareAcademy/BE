package com.jogakbo.domain.proposal.controller;

import com.jogakbo.domain.proposal.dto.ArtistProposals;
import com.jogakbo.domain.proposal.service.GoodsProposalService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
@Tag(name = "ArtistGoodsProposal", description = "작가 굿즈 제안 관리")
public class ArtistGoodsProposalController {
    private final GoodsProposalService proposals;

    @Operation(summary = "받은 굿즈 제안 목록", description = """
            본인에게 온 제안을 최근순으로 조회합니다. NEW, ACCEPTED, DECLINED 탭과 탭 전체 건수를 반환합니다.
            희망 가격 구간은 원본 USD 통화와 함께 표시합니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 탭 또는 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @GetMapping("/artists/me/proposals")
    public BaseResponse<ArtistProposals.Inbox> inbox(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "조회할 굿즈 제안 분류", schema = @Schema(allowableValues = {"NEW", "ACCEPTED", "DECLINED"}, defaultValue = "NEW"), example = "NEW")
            @RequestParam(defaultValue = "NEW") String bucket,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0")) @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20")) @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(proposals.inbox(memberId, ArtistProposals.Bucket.parse(bucket), PageQuery.parse(page, size)));
    }

    @Operation(summary = "받은 굿즈 제안 상세", description = "본인에게 온 제안 원본과 기획 폼에 채울 값, 가능한 동작과 현재 버전을 조회합니다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인에게 온 제안을 찾을 수 없음")
    @GetMapping("/artists/me/proposals/{proposalId}")
    public BaseResponse<ArtistProposals.Detail> received(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "굿즈 제안 목록 응답의 제안 ID", example = "77") @PathVariable Long proposalId) {
        return BaseResponse.success(proposals.received(memberId, proposalId));
    }

    @Operation(summary = "굿즈 제안 반려", description = """
            새 제안에 상세에서 받은 expectedVersion을 보내 반려합니다. 반려 사유는 선택이며 내부에만 저장합니다.
            같은 버전과 사유로 다시 보내면 기존 결과를 반환하고 알림은 한 번만 저장합니다.
            """)
    @ApiResponse(responseCode = "200", description = "반려 완료")
    @ApiResponse(responseCode = "400", description = "잘못된 버전 또는 반려 사유")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인에게 온 제안을 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "오래된 버전 또는 이미 처리한 제안")
    @PostMapping("/proposals/{proposalId}/decline")
    public BaseResponse<ArtistProposals.Declined> decline(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "굿즈 제안 목록 응답의 제안 ID", example = "77") @PathVariable Long proposalId,
            @RequestBody @Valid ArtistProposals.DeclineRequest request) {
        return BaseResponse.success(proposals.decline(memberId, proposalId, request));
    }
}
