package com.jogakbo.domain.artist.controller;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jogakbo.domain.artist.dto.request.ArtistFollowNotificationRequest;
import com.jogakbo.domain.artist.dto.request.ArtistProfileUpdateRequest;
import com.jogakbo.domain.artist.dto.request.ArtistSearchRequest;
import com.jogakbo.domain.artist.dto.request.ArtistBoatRequest;
import com.jogakbo.domain.artist.dto.response.ArtistBoatItem;
import com.jogakbo.domain.artist.service.ArtistBoatService;
import com.jogakbo.domain.artist.dto.response.ArtistFollowNotificationResponse;
import com.jogakbo.domain.artist.dto.response.ArtistFollowResponse;
import com.jogakbo.domain.artist.dto.response.ArtistListItem;
import com.jogakbo.domain.artist.dto.response.ArtistProfileResponse;
import com.jogakbo.domain.artist.dto.response.ArtistProfileUpdateResponse;
import com.jogakbo.domain.artist.dto.response.ArtistUnfollowResponse;
import com.jogakbo.domain.artist.service.ArtistFollowService;
import com.jogakbo.domain.artist.service.ArtistProfileEditor;
import com.jogakbo.domain.artist.service.ArtistQueryService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageResponse;
import com.jogakbo.global.exception.InvalidInputException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Artist", description = "작가")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/artists")
public class ArtistController {
    private final ArtistQueryService artists;
    private final ArtistFollowService follows;
    private final ArtistProfileEditor profiles;
    private final ArtistBoatService boats;

    @Operation(summary = "작가 목록 조회", description = """
            활동명·로마자·게시물 본문·공개 공동제작/수요조사 제목으로 검색합니다. 로그인하면 내 팔로우 여부가 표시됩니다.
            추천순은 진행 중인 배·곧 출항·최근 게시물·인기·신규 여부와 로그인한 팬의 활동 취향 및 내 나라를 반영합니다.
            이미 팔로우한 작가는 추천 우선순위가 낮아지며, KST 기준 하루 단위로 순서가 조금 바뀔 수 있습니다.
            장르·활동 상태·굿즈 종류는 같은 그룹 안에서 OR, 그룹 사이는 AND입니다.
            새 작가는 승인 시각(없으면 등록 시각)부터 30일, 곧 출항은 모집 마감까지 3일 이내입니다.
            진행 중인 배는 모집 중·결제 진행·제작 중 공동제작이며, 미발행·실패 결정 대기는 제외합니다.
            작품 미리보기는 최근 이미지 게시물 3건에서 중복을 제거한 최대 3장입니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 검색 조건")
    @GetMapping
    public BaseResponse<PageResponse<ArtistListItem>> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "활동명·로마자·게시물·공개 배 제목 검색어. %와 _도 일반 문자", example = "하린")
            @RequestParam(required = false) String keyword,
            @Parameter(description = "장르 코드. 여러 개는 쉼표로 구분", example = "ILLUSTRATION,WEBTOON")
            @RequestParam(required = false) String genres,
            @Parameter(description = "쉼표로 구분: HAS_ACTIVE_PROJECT, DEPARTING_SOON(D-3), NEW_ARTIST(승인 후30일)")
            @RequestParam(required = false) String activityStatuses,
            @Parameter(description = "쉼표로 구분: KEYRING, STICKER, POSTCARD, ACRYLIC_STAND, OTHER")
            @RequestParam(required = false) String goodsTypes,
            @Parameter(description = "목록에 적용할 정렬 기준", schema = @Schema(implementation = ArtistSearchRequest.Sort.class, defaultValue = "RECOMMENDED"))
            @RequestParam(defaultValue = "RECOMMENDED") String sort,
            @Parameter(description = "조회할 페이지 번호. 첫 페이지는 0입니다.", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "한 페이지에 표시할 항목 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        ArtistSearchRequest request = ArtistSearchRequest.parse(keyword, genres, activityStatuses, goodsTypes,
                sort, page, size);
        return BaseResponse.success(artists.list(memberId, request));
    }

    @Operation(summary = "작가 나룻배 목록", description = """
            공개 작가의 열린 수요조사와 공동제작을 마감일 오름차순·ID 내림차순·종류 순으로 조회합니다.
            생략하면 전체, SURVEY는 응답 가능한 조사, UPCOMING은 모집·미완료 결제,
            SAILING은 결제 완료·제작, COMPLETED는 발송 완료·실패(목표 미달 결정 대기 포함)입니다.
            로그인한 팬의 응답 수량·탑승/대기 상태만 반환합니다. 비로그인은 내 상태가 null입니다.
            수요조사 설명은 발행 시 저장한 소개 문구이며, 기존/미입력 자료는 null입니다.
            원화 기준 금액과 회원 표시 통화의 참고 금액을 구분합니다.
            """)
    @ApiResponse(responseCode = "200", description = "조회 성공. 없는 항목은 빈 목록")
    @ApiResponse(responseCode = "400", description = "잘못된 작가 ID·칩·페이지 조건")
    @ApiResponse(responseCode = "404", description = "공개 작가를 찾을 수 없음")
    @GetMapping("/{artistId}/boats")
    public BaseResponse<PageResponse<ArtistBoatItem>> boats(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "공개 작가 ID", example = "3") @PathVariable String artistId,
            @Parameter(description = "생략 시 전체. SURVEY, UPCOMING, SAILING, COMPLETED") @RequestParam(required = false) String status,
            @Parameter(description = "0부터 시작하는 페이지", schema = @Schema(type = "integer", minimum = "0", defaultValue = "0"))
            @RequestParam(defaultValue = "0") String page,
            @Parameter(description = "페이지 크기 1~100", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(boats.list(memberId, parseArtistId(artistId), ArtistBoatRequest.parse(status, page, size)));
    }

    @Operation(summary = "작가 프로필 조회", description = "로그인하면 내 팔로우 여부와 작가별 알림 설정을 확인할 수 있습니다.")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "잘못된 작가 ID")
    @ApiResponse(responseCode = "404", description = "작가를 찾을 수 없음")
    @GetMapping("/{artistId}")
    public BaseResponse<ArtistProfileResponse> getProfile(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "작가 목록 또는 프로필 응답의 작가 ID", schema = @Schema(type = "integer", format = "int64"), example = "3")
            @PathVariable String artistId) {
        return BaseResponse.success(artists.getProfile(memberId, parseArtistId(artistId)));
    }

    @Operation(summary = "공개 작가 프로필 편집",
            description = "공개 필드를 부분 수정하고, 새 활동명은 관리자 심사를 위해 접수합니다.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(schema = @Schema(implementation = ArtistProfileUpdateRequest.class))))
    @PatchMapping("/me")
    public BaseResponse<ArtistProfileUpdateResponse> editProfile(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId, @RequestBody ObjectNode request) {
        return BaseResponse.success(profiles.update(memberId, request));
    }

    @Operation(summary = "작가 팔로우", description = """
            로그인한 팬이 작가를 팔로우합니다. 처음에는 두 알림 설정을 모두 켭니다.
            같은 요청을 다시 보내면 현재 팔로워 수와 기존 알림 설정을 반환합니다.
            """)
    @ApiResponse(responseCode = "200", description = "팔로우 상태와 알림 설정 반환")
    @ApiResponse(responseCode = "400", description = "잘못된 작가 ID")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "활성 USER(FAN·ARTIST) 계정 필요")
    @ApiResponse(responseCode = "404", description = "작가를 찾을 수 없음")
    @PutMapping("/{artistId}/follow")
    public BaseResponse<ArtistFollowResponse> follow(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "작가 목록 또는 프로필 응답의 작가 ID", schema = @Schema(type = "integer", format = "int64"), example = "3")
            @PathVariable String artistId) {
        return BaseResponse.success(follows.follow(memberId, parseArtistId(artistId)));
    }

    @Operation(summary = "작가 언팔로우", description = """
            팔로우 관계와 작가별 알림 설정을 삭제합니다. 팔로우 관계가 없어도 성공합니다.
            """)
    @ApiResponse(responseCode = "200", description = "언팔로우 상태 반환")
    @ApiResponse(responseCode = "400", description = "잘못된 작가 ID")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "활성 USER(FAN·ARTIST) 계정 필요")
    @ApiResponse(responseCode = "404", description = "작가를 찾을 수 없음")
    @DeleteMapping("/{artistId}/follow")
    public BaseResponse<ArtistUnfollowResponse> unfollow(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "작가 목록 또는 프로필 응답의 작가 ID", schema = @Schema(type = "integer", format = "int64"), example = "3")
            @PathVariable String artistId) {
        return BaseResponse.success(follows.unfollow(memberId, parseArtistId(artistId)));
    }

    @Operation(summary = "작가별 알림 설정", description = "팔로우한 작가의 두 알림 중 요청으로 받은 값만 저장합니다.")
    @ApiResponse(responseCode = "200", description = "저장된 알림 설정 반환")
    @ApiResponse(responseCode = "400", description = "잘못된 요청 값")
    @ApiResponse(responseCode = "401", description = "인증 필요")
    @ApiResponse(responseCode = "403", description = "활성 USER(FAN·ARTIST) 계정 필요")
    @ApiResponse(responseCode = "404", description = "작가를 찾을 수 없음")
    @ApiResponse(responseCode = "409", description = "팔로우 관계가 없음")
    @PatchMapping("/{artistId}/follow/notifications")
    public BaseResponse<ArtistFollowNotificationResponse> updateFollowNotifications(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "작가 목록 또는 프로필 응답의 작가 ID", schema = @Schema(type = "integer", format = "int64"), example = "3")
            @PathVariable String artistId,
            @RequestBody ArtistFollowNotificationRequest request) {
        return BaseResponse.success(follows.updateNotifications(memberId, parseArtistId(artistId),
                request.newProjectValue(), request.productionUpdateValue()));
    }

    private long parseArtistId(String artistId) {
        try {
            long id = Long.parseLong(artistId);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            // 양의 정수가 아닌 경로 값은 같은 응답으로 처리합니다.
        }
        throw new InvalidInputException("artistId: 양의 정수를 입력해 주세요.");
    }
}
