package com.jogakbo.domain.post.controller;

import com.jogakbo.domain.post.dto.response.PostFeed;
import com.jogakbo.domain.post.dto.response.PostView;
import com.jogakbo.domain.post.service.ArtistPostQueryService;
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
@RequestMapping("/api/v1")
@Tag(name = "ArtistPost", description = "작가 게시물")
public class ArtistPostReadController {
    private final ArtistPostQueryService posts;

    @Operation(summary = "작가 게시물 목록 조회", description = """
            공개 작가의 게시물을 최근순으로 조회합니다. 프로필 게시물 탭과 굿즈 제안의 작품 선택에 사용합니다.
            이미지 순서를 유지합니다. 로그인한 팬의 좋아요 여부를 함께 표시합니다.
            팔로우한 작가의 첫 페이지를 성공적으로 열면 본인 관계의 새 소식 확인 시각만 갱신합니다.
            익명 조회·두 번째 이후 페이지는 확인 처리하지 않고, 다른 팬의 관계에는 영향을 주지 않습니다. 확인 시각은 뒤로 가지 않습니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 페이지 조건")
    @ApiResponse(responseCode = "404", description = "공개 작가를 찾을 수 없음")
    @GetMapping("/artists/{artistId}/posts")
    public BaseResponse<PageResponse<PostView>> list(
            @Parameter(description = "작가 목록 또는 프로필 응답의 작가 ID", example = "3") @PathVariable Long artistId,
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0")) @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20")) @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(posts.list(artistId, memberId, PageQuery.parse(page, size)));
    }

    @Operation(summary = "게시물 상세 조회", description = "공개 작가의 게시물 본문, 이미지, 작가와 연결된 항목을 조회합니다. 로그인 없이 조회할 수 있습니다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "공개 게시물을 찾을 수 없음")
    @GetMapping("/posts/{postId}")
    public BaseResponse<PostView> detail(@Parameter(description = "게시물 응답의 게시물 ID", example = "501") @PathVariable Long postId,
                                         @Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(posts.detail(postId, memberId));
    }

    @Operation(summary = "팔로우 작가 소식 피드 조회", description = """
            팔로우한 공개 작가가 최근 7일 동안 올린 게시물을 최신순으로 조회합니다.
            열린 수요조사와 모집 중 공동제작은 마감순 최대 3건과 전체 건수, 내 응답·탑승 상태를 반환합니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 페이지 조건")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "팬 권한 필요")
    @GetMapping("/posts/feed")
    public BaseResponse<PostFeed> feed(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0")) @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20")) @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(posts.feed(memberId, PageQuery.parse(page, size)));
    }
}
