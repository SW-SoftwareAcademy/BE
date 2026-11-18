package com.jogakbo.domain.terms.controller;

import com.jogakbo.domain.terms.dto.response.TermsResponse;
import com.jogakbo.domain.terms.service.TermsService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Terms", description = "약관")
@SecurityRequirements
@RestController
@RequiredArgsConstructor
public class TermsController {

    private final TermsService termsService;

    @Operation(summary = "약관 조회", description = "게시된 약관을 조회합니다. 게시 전에는 빈 목록을 반환합니다.")
    @GetMapping("/api/v1/terms")
    public BaseResponse<TermsResponse> terms(
            @Parameter(description = "비워 두면 가입 약관을 조회합니다. ARTIST는 작가 약관입니다.",
                    schema = @Schema(allowableValues = {"SIGNUP", "ARTIST"}))
            @RequestParam(required = false) String group
    ) {
        return BaseResponse.success(termsService.getTerms(StringUtils.hasLength(group) ? group : "SIGNUP"));
    }
}
