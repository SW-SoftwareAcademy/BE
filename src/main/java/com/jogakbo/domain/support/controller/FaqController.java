package com.jogakbo.domain.support.controller;

import com.jogakbo.domain.support.dto.response.FaqsResponse;
import com.jogakbo.domain.support.service.FaqQueryService;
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

@Tag(name = "Support", description = "사용자 고객센터")
@RestController
@RequiredArgsConstructor
public class FaqController {
    private final FaqQueryService faqs;

    @Operation(summary = "자주 묻는 질문 조회", description = """
            비로그인도 조회할 수 있습니다. 언어는 명시적 lang → 회원 저장 언어 → ko 순서입니다.
            저장 언어의 지역 코드(en-US 등)는 기본 언어로 읽으며 지원하지 않는 저장 언어는 ko를 사용합니다.
            명시적 lang은 소문자 ko/en/ja/fil만 허용하고 빈 값도 400 GLOBAL400입니다.
            선택 언어에 저장된 질문 전체를 displayOrder, faqId 오름차순으로 한 번에 반환합니다.
            FAQ나 해당 언어 번역이 없으면 200과 faqs=[]를 반환하며 다른 언어로 답변을 만들지 않습니다.
            화면의 다섯 항목은 예시이며 개수를 다섯 개로 제한하지 않습니다. 펼치기·접기와 고정 안내는 앱에서 처리합니다.
            승인된 운영 문구·번역은 별도로 등록해야 합니다. 관리자 편집·1:1 문의는 제공하지 않습니다.
            """)
    @ApiResponse(responseCode = "200", description = "질문 목록 조회 성공. 등록된 번역이 없으면 빈 배열")
    @ApiResponse(responseCode = "400", description = "GLOBAL400: 지원하지 않는 lang",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @ApiResponse(responseCode = "500", description = "GLOBAL500: 서버 내부 오류",
            content = @Content(schema = @Schema(implementation = BaseResponse.class)))
    @GetMapping(value = "/api/v1/support/faqs", produces = "application/json")
    public BaseResponse<FaqsResponse> list(
            @Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
            @Parameter(description = "질문·답변 언어. 생략하면 회원 저장 언어, 비로그인은 ko를 사용합니다.",
                    schema = @Schema(allowableValues = {"ko", "en", "ja", "fil"}), example = "ko")
            @RequestParam(required = false) String lang
    ) {
        return BaseResponse.success(faqs.list(lang, memberId));
    }
}
