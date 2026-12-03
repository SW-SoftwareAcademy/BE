package com.jogakbo.domain.review.controller;

import com.jogakbo.domain.review.dto.response.ReviewHelpfulResponse;
import com.jogakbo.domain.review.dto.response.ReviewPage;
import com.jogakbo.domain.review.service.ReviewHelpfulService;
import com.jogakbo.domain.review.service.ReviewQueryService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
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
@RequestMapping("/api/v1")
@Tag(name = "BoardingReview", description = "사용자 탑승 후기 조회와 도움돼요")
public class ReviewController {
    private final ReviewQueryService reviews;
    private final ReviewHelpfulService helpful;

    @Operation(summary = "탑승 후기 조회", description = """
            작가 프로필과 공동제작 상세가 함께 사용하는 API입니다. 공동제작 상세의 artistId로 호출합니다.
            로그인 없이 공개 후기를 최신 작성일·ID 내림차순으로 조회하며, 로그인한 팬의 도움돼요 여부를 포함합니다.
            탭 미리보기는 size=2, 모두 보기는 page를 증가시켜 조회합니다. pageInfo.page + 1 >= totalPages면 종료합니다.
            summary는 페이지와 관계없이 해당 작가의 전체 공개 후기를 집계하며 projectId가 있으면 해당 공동제작만 집계합니다. 비율은 항목별 반올림하며 합이 100과 다를 수 있습니다.
            최빈 평가가 동률이면 문구 오름차순입니다. 후기가 없으면 totalCount=0, topLabel=null, topRatio=0, distribution=[]입니다.
            평가 문구는 저장값을 보존합니다. 내려간 공동제작 및 비공개 작가의 후기는 공개하지 않습니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공. 후기가 없어도 200")
    @ApiResponse(responseCode = "400", description = "잘못된 페이지 조건 GLOBAL400")
    @ApiResponse(responseCode = "404", description = "작가 없음 ARTIST404_01")
    @GetMapping("/artists/{artistId}/reviews")
    public BaseResponse<ReviewPage> list(
            @Parameter(description = "작가 프로필 또는 공동제작 상세 응답의 작가 ID", example = "3") @PathVariable Long artistId,
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "선택하면 해당 공동제작의 후기와 summary만 반환합니다") @RequestParam(required = false) Long projectId,
            @Parameter(description = "페이지 번호(0부터)", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0")) @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "페이지 크기, 탭 미리보기는 2", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20")) @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(reviews.list(artistId, projectId, memberId, PageQuery.parse(page, size)));
    }

    @Operation(summary = "후기 도움돼요", description = "인증된 팬이 호출합니다. 본문 없음. 반복·동시 요청은 수를 중복 증가시키지 않습니다. 자신의 후기는 409입니다.")
    @ApiResponse(responseCode = "200", description = "helpful=true 및 등록 후 helpfulCount")
    @ApiResponse(responseCode = "401", description = "인증 필요 AUTH401")
    @ApiResponse(responseCode = "403", description = "활성 USER 권한 필요 AUTH403")
    @ApiResponse(responseCode = "404", description = "공개 후기 없음 REVIEW404_01")
    @ApiResponse(responseCode = "409", description = "자기 후기 제한 REVIEW409_01")
    @PutMapping("/reviews/{reviewId}/helpful")
    public BaseResponse<ReviewHelpfulResponse> put(
            @Parameter(description = "후기 조회 응답의 reviewId", example = "901") @PathVariable Long reviewId,
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(helpful.change(memberId, reviewId, true));
    }

    @Operation(summary = "후기 도움돼요 취소", description = "인증된 팬 본인의 도움돼요만 취소합니다. 본문 없음. 누르지 않았거나 반복 취소해도 200이며 다른 팬의 관계는 유지됩니다.")
    @ApiResponse(responseCode = "200", description = "helpful=false 및 취소 후 helpfulCount")
    @ApiResponse(responseCode = "401", description = "인증 필요 AUTH401")
    @ApiResponse(responseCode = "403", description = "활성 USER 권한 필요 AUTH403")
    @ApiResponse(responseCode = "404", description = "공개 후기 없음 REVIEW404_01")
    @DeleteMapping("/reviews/{reviewId}/helpful")
    public BaseResponse<ReviewHelpfulResponse> delete(
            @Parameter(description = "후기 조회 응답의 reviewId", example = "901") @PathVariable Long reviewId,
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(helpful.change(memberId, reviewId, false));
    }
}
