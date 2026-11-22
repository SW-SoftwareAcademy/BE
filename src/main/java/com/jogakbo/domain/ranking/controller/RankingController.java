package com.jogakbo.domain.ranking.controller;

import com.jogakbo.domain.ranking.dto.response.RankingResponses;
import com.jogakbo.domain.ranking.entity.RankingMode;
import com.jogakbo.domain.ranking.service.RankingService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Rankings", description = "작가·공동제작 랭킹")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/rankings")
public class RankingController {
    private final RankingService rankings;

    @Operation(summary = "작가 랭킹 조회", description = "매주 월요일 갱신합니다. 국가 데이터가 부족하면 전체 순위를 표시합니다.")
    @GetMapping("/artists")
    public BaseResponse<RankingResponses.Artists> artists(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "작가 순위를 매길 기준",
                    schema = @Schema(allowableValues = {"FOLLOWER_GROWTH", "BOARDING", "NEW_ARTIST"}, defaultValue = "FOLLOWER_GROWTH"))
            @RequestParam(defaultValue = "FOLLOWER_GROWTH") String criteria,
            @Parameter(description = "집계할 두 글자 국가 코드 또는 ALL. 생략하면 로그인한 팬의 현재 국가를 사용합니다.", example = "JP")
            @RequestParam(required = false) String countryCode,
            @Parameter(description = "받을 순위 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(rankings.artists(memberId, RankingMode.artistCriterion(criteria), countryCode,
                PageQuery.parse("0", size).getPageSize()));
    }

    @Operation(summary = "인기 공동제작 랭킹 조회", description = """
            공개 모집 중인 공동제작을 유효 탑승 수량으로 정렬합니다. 실시간은 5분마다 갱신합니다.
            주간과 월간은 서울 시간 기준 직전 7일과 30일을 매일 집계합니다.
            """)
    @GetMapping("/projects")
    public BaseResponse<RankingResponses.Projects> projects(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "탑승 수량을 집계할 기간",
                    schema = @Schema(allowableValues = {"REALTIME", "WEEKLY", "MONTHLY"}, defaultValue = "REALTIME"))
            @RequestParam(defaultValue = "REALTIME") String period,
            @Parameter(description = "집계할 두 글자 국가 코드 또는 ALL. 생략하면 로그인한 팬의 현재 국가를 사용합니다.", example = "JP")
            @RequestParam(required = false) String countryCode,
            @Parameter(description = "받을 순위 수", schema = @Schema(type = "integer", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(rankings.projects(memberId, RankingMode.projectPeriod(period), countryCode,
                PageQuery.parse("0", size).getPageSize()));
    }
}
