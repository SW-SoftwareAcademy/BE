package com.jogakbo.domain.common.controller;

import com.jogakbo.domain.common.dto.response.CountriesResponse;
import com.jogakbo.domain.common.service.CountryQueryService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Common", description = "사용자 공통 조회")
@RestController
@RequiredArgsConstructor
public class CountryController {
    private final CountryQueryService countries;

    @Operation(summary = "지원 국가 목록 조회", description = """
            비로그인도 조회할 수 있습니다. 언어는 명시적 lang → 회원 저장 언어 → ko 순서입니다.
            저장 언어의 지역 코드(en-US 등)는 기본 언어로 읽으며 지원하지 않는 저장 언어는 ko를 사용합니다.
            명시적 lang은 소문자 ko/en/ja/fil만 허용하고 빈 값도 400 GLOBAL400입니다.
            JP, US, PH, KR 순서로 반환합니다. USDC 지원 정보는 JP/US/PH=true, KR=false입니다.
            공용 국가 목록은 배송 가능 목록이 아닙니다. 기존 공동제작의 JP/US/PH 제한은 유지됩니다.
            랭킹의 전체 국가(ALL)는 앱이 추가하며 랭킹 조회는 회원의 현재 위치를 변경하지 않습니다.
            작가 등록 폼은 registrationPolicy.shippingCountries의 배송비와 version을 사용합니다.
            shippingSupported와 shippingCountries는 같은 저장 스냅샷입니다. 설정 전에는 version=0, 빈 배열입니다.
            displayExchangeRate는 실제 유효한 설정이 있을 때만 반환하며 rate는 정밀 문자열입니다.
            수동 환율은 발표 시각이 없어 asOf=null입니다. DDP 정책 미확정인 dutiesIncluded도 null입니다.
            """)
    @ApiResponse(responseCode = "200", description = "국가 목록 조회 성공")
    @ApiResponse(responseCode = "400", description = "GLOBAL400: 지원하지 않는 lang",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "500", description = "GLOBAL500: 서버 내부 오류",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @GetMapping(value = "/api/v1/countries", produces = "application/json")
    public BaseResponse<CountriesResponse> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "국가 이름 언어. 생략하면 회원 저장 언어, 비로그인은 ko를 사용합니다.",
                    schema = @Schema(allowableValues = {"ko", "en", "ja", "fil"}), example = "ko")
            @RequestParam(required = false) String lang
    ) {
        return BaseResponse.success(countries.list(lang, memberId));
    }
}
