package com.jogakbo.domain.project.controller;

import com.jogakbo.domain.project.dto.request.ProjectListRequest;
import com.jogakbo.domain.project.dto.response.ProjectDetailResponse;
import com.jogakbo.domain.project.dto.response.ProjectInquiryItem;
import com.jogakbo.domain.project.dto.response.ProjectLikeResponse;
import com.jogakbo.domain.project.dto.response.ProjectListItem;
import com.jogakbo.domain.project.dto.response.ProjectUpdatesResponse;
import com.jogakbo.domain.project.service.ProjectInquiryQueryService;
import com.jogakbo.domain.project.service.ProjectLikeService;
import com.jogakbo.domain.project.service.ProjectQueryService;
import com.jogakbo.domain.project.service.ProjectUpdateQueryService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Project", description = "공동제작")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/projects")
public class ProjectController {
    private final ProjectQueryService projects;
    private final ProjectLikeService likes;
    private final ProjectInquiryQueryService inquiries;
    private final ProjectUpdateQueryService updates;

    @Operation(summary = "공동제작 목록 조회", description = """
            공개 공동제작을 모집 마감순으로 조회합니다.
            size를 생략하면 페이지당 20개를 반환합니다. 무한 스크롤은 page=0부터 조회합니다.
            응답의 pageInfo.page + 1이 pageInfo.totalPages보다 작을 때 다음 page를 요청합니다.
            명시한 나라를 우선하고, 로그인한 팬이 나라를 생략하면 회원의 현재 위치를 사용합니다.
            비로그인 상태로 나라를 생략하면 전체 나라를 조회합니다. 지원 국가 확정 전에는 JP, US, PH를 받습니다.
            결제 인원 집계는 결제 도메인 연동 후 제공됩니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 검색 조건")
    @GetMapping
    public BaseResponse<PageResponse<ProjectListItem>> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(schema = @Schema(allowableValues = {"RECRUITING", "PAYMENT", "PRODUCTION", "SHIPPED"}))
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "DEADLINE") String sort,
            @Parameter(example = "JP") @RequestParam(required = false) String countryCode,
            @Parameter(schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(projects.list(memberId, ProjectListRequest.parse(status, sort, countryCode, page, size)));
    }

    @Operation(summary = "공동제작 상세 조회", description = """
            모집·제작 현황, 단가 구간, 나라별 배송 정보를 공개합니다.
            로그인하면 내 나라 배송 가능 여부와 본인의 작가 팔로우·공동제작 좋아요 여부가 표시됩니다.
            내 탑승과 결제·환불 집계는 관련 도메인 연동 후 제공됩니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 공동제작 ID")
    @ApiResponse(responseCode = "404", description = "공동제작을 찾을 수 없음")
    @GetMapping("/{projectId}")
    public BaseResponse<ProjectDetailResponse> detail(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(schema = @Schema(type = "integer", format = "int64"), example = "21")
            @PathVariable String projectId) {
        return BaseResponse.success(projects.detail(memberId, parseId(projectId)));
    }

    @Operation(summary = "공동제작 좋아요", description = "로그인한 팬의 좋아요를 저장합니다. 이미 저장되어 있으면 현재 상태를 반환합니다.")
    @ApiResponse(responseCode = "200", description = "좋아요 상태 반환")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "404", description = "공동제작을 찾을 수 없음")
    @PutMapping("/{projectId}/like")
    public BaseResponse<ProjectLikeResponse> like(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(schema = @Schema(type = "integer", format = "int64"), example = "21")
            @PathVariable String projectId) {
        return BaseResponse.success(likes.changeLike(memberId, parseId(projectId), true));
    }

    @Operation(summary = "공동제작 좋아요 취소", description = "본인의 좋아요를 취소합니다. 좋아요가 없는 경우에도 성공합니다.")
    @ApiResponse(responseCode = "200", description = "좋아요 상태 반환")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "404", description = "공동제작을 찾을 수 없음")
    @DeleteMapping("/{projectId}/like")
    public BaseResponse<ProjectLikeResponse> unlike(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(schema = @Schema(type = "integer", format = "int64"), example = "21")
            @PathVariable String projectId) {
        return BaseResponse.success(likes.changeLike(memberId, parseId(projectId), false));
    }

    @Operation(summary = "공동제작 문의 목록", description = "최신 문의와 답변을 조회합니다. 비밀 문의의 본문과 답변은 작성자에게만 표시합니다.")
    @ApiResponse(responseCode = "200", description = "문의 목록 조회 성공")
    @ApiResponse(responseCode = "404", description = "공동제작을 찾을 수 없음")
    @GetMapping("/{projectId}/inquiries")
    public BaseResponse<PageResponse<ProjectInquiryItem>> listInquiries(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(schema = @Schema(type = "integer", format = "int64"), example = "21")
            @PathVariable String projectId,
            @Parameter(schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(inquiries.list(memberId, parseId(projectId), PageQuery.parse(page, size)));
    }

    @Operation(summary = "제작 진행 소식 조회", description = """
            공동제작의 공개 소식을 최신순으로 조회합니다.
            나라별 발송 소식은 탑승 관계가 연동된 뒤 제공합니다.
            """)
    @ApiResponse(responseCode = "200", description = "제작 진행 소식 조회 성공")
    @ApiResponse(responseCode = "404", description = "공동제작을 찾을 수 없음")
    @GetMapping("/{projectId}/updates")
    public BaseResponse<ProjectUpdatesResponse> listUpdates(
            @Parameter(schema = @Schema(type = "integer", format = "int64"), example = "21")
            @PathVariable String projectId) {
        return BaseResponse.success(updates.list(parseId(projectId)));
    }

    private long parseId(String projectId) {
        try {
            long id = Long.parseLong(projectId);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            // 양의 정수가 아닌 경로 값은 같은 응답으로 처리합니다.
        }
        throw new InvalidInputException("projectId: 양의 정수를 입력해 주세요.");
    }
}
