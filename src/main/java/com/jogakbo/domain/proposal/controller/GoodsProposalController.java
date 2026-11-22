package com.jogakbo.domain.proposal.controller;

import com.jogakbo.domain.proposal.dto.ProposalResponses;
import com.jogakbo.domain.proposal.service.GoodsProposalService;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
@Tag(name = "GoodsProposal", description = "팬 굿즈 제안")
public class GoodsProposalController {
    private final GoodsProposalService proposals;

    @Operation(summary = "굿즈 제안 보내기", description = """
            팬이 공개 작가에게 굿즈 제안을 보냅니다. 작품 게시물 또는 직접 입력한 텍스트를 선택해 보낼 수 있습니다.
            희망 가격대는 선택 사항이며 팬이 고른 USD 가격 구간을 보존합니다.
            """)
    @ApiResponse(responseCode = "201", description = "제안 등록 완료")
    @ApiResponse(responseCode = "400", description = "잘못된 입력 또는 작품 선택 중복")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "팬 권한 필요")
    @ApiResponse(responseCode = "404", description = "공개 작가 또는 해당 작가의 게시물을 찾을 수 없음")
    @PostMapping("/artists/{artistId}/proposals")
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<ProposalResponses.Created> submit(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "작가 목록 또는 프로필 응답의 작가 ID", example = "3") @PathVariable Long artistId, @RequestBody @Valid ProposalResponses.Request request) {
        return BaseResponse.success(proposals.submit(memberId, artistId, request));
    }

    @Operation(summary = "내 굿즈 제안 목록 조회", description = "본인이 보낸 제안을 최신순으로 조회합니다. 발행된 수요조사 또는 공동제작 ID를 포함합니다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "팬 권한 필요")
    @GetMapping("/members/me/proposals")
    public BaseResponse<PageResponse<ProposalResponses.MyProposal>> sentByFan(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0")) @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20")) @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(proposals.sentByFan(memberId, PageQuery.parse(page, size)));
    }
}
