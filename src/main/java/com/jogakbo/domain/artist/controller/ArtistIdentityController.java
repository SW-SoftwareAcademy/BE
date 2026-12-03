package com.jogakbo.domain.artist.controller;

import com.jogakbo.domain.artist.service.ArtistIdentityService;
import com.jogakbo.global.common.BaseResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/artists/me")
@Tag(name = "ArtistIdentity", description = "작가 본인확인(실명)")
public class ArtistIdentityController {
    private final ArtistIdentityService service;

    @GetMapping("/identity-verification")
    @Operation(summary = "작가 인증 이름 조회", description = """
            승인된 작가 본인의 본인확인 상태와 확인된 성명을 조회합니다. 활동 심사(작가 승인)와는 별개입니다.
            정산 계좌 예금주를 비교해 보는 용도이며, 서버는 예금주 일치를 자동 판정하지 않습니다.
            """)
    public BaseResponse<ArtistIdentityService.Status> status(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(service.status(memberId));
    }

    @PostMapping("/identity-verifications")
    @Operation(summary = "작가 본인확인 시작", description = """
            앱은 응답의 storeId·channelKey·identityVerificationId로 포트원 SDK requestIdentityVerification을 호출한 뒤 완료 확인을 부릅니다.
            1시간 안에 다시 부르면 같은 거래 ID를 돌려줍니다. 서버 설정이 없으면 503입니다.
            """)
    public BaseResponse<ArtistIdentityService.Request> start(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId) {
        return BaseResponse.success(service.start(memberId));
    }

    @PostMapping("/identity-verifications/{identityVerificationId}/complete")
    @Operation(summary = "작가 본인확인 완료 확인", description = """
            서버가 포트원에서 결과를 조회해 성공한 경우에만 성명을 저장합니다. 본문은 없으며 앱이 보낸 성명은 받지 않습니다.
            같은 거래를 다시 보내면 저장된 결과를 돌려줍니다. 미완료 409(ARTIST409_60), 실패·만료 409(ARTIST409_61),
            인정할 수 없는 결과 409(ARTIST409_62), 본인 요청이 아니면 404입니다.
            """)
    public BaseResponse<ArtistIdentityService.Status> complete(@Parameter(hidden = true) @AuthenticationPrincipal Long memberId,
                                                               @PathVariable String identityVerificationId) {
        return BaseResponse.success(service.complete(memberId, identityVerificationId));
    }
}
