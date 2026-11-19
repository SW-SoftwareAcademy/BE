package com.jogakbo.domain.post.controller;

import com.jogakbo.domain.post.dto.request.PostCreateRequest;
import com.jogakbo.domain.post.service.ArtistPostService;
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
@RequiredArgsConstructor
@RequestMapping("/api/v1/posts")
@Tag(name = "ArtistPost", description = "작가 게시물")
public class ArtistPostController {
    private final ArtistPostService posts;

    @Operation(summary = "작가 게시물 올리기", description = """
            승인된 작가가 소식과 본인의 POST_IMAGE 사진을 올립니다. 본인 공동제작을 연결할 수 있습니다.
            결제가 끝난 공동제작에서 탑승자 알림을 선택해 처음 소식을 올리면 제작이 시작됩니다.
            제작 중인 공동제작에 샘플 사진을 등록하면 나라별 발송이 열리고 탑승자에게 알림을 보냅니다.
            """,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PostCreateRequest.class),
                            examples = {
                                    @ExampleObject(name = "generalPost", summary = "일반 소식", value = """
                                            {"content": "새 작품을 준비 중이에요.", "notifyParticipants": false}
                                            """),
                                    @ExampleObject(name = "projectUpdate", summary = "공동제작 탑승자에게 소식 보내기", value = """
                                            {"content": "제작을 시작했어요.", "linkType": "PROJECT",
                                             "linkedProjectId": 21, "notifyParticipants": true}
                                            """),
                                    @ExampleObject(name = "sampleCompleted", summary = "샘플 완료 사진 등록",
                                            description = "imageFileIds를 본인이 올린 POST_IMAGE 파일 ID로 바꿔 주세요.",
                                            value = """
                                                    {"content": "샘플이 완성됐어요.", "linkType": "PROJECT",
                                                     "linkedProjectId": 21, "productionMilestone": "SAMPLE_COMPLETED", "imageFileIds": [41]}
                                                    """)
                            })))
    @ApiResponse(responseCode = "201", description = "게시물 등록 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 공동제작 연결 또는 필수 샘플 사진 누락")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "승인된 작가 권한 필요")
    @ApiResponse(responseCode = "404", description = "본인의 공동제작 또는 게시물 사진을 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "공동제작 상태가 올바르지 않거나 샘플이 이미 등록됨")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<ArtistPostService.Created> create(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId, @Valid @RequestBody PostCreateRequest request) {
        return BaseResponse.success(posts.create(memberId, request));
    }
}
