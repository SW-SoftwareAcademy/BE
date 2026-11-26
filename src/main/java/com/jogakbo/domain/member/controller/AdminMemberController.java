package com.jogakbo.domain.member.controller;

import com.jogakbo.domain.member.dto.request.AdminMemberRequests;
import com.jogakbo.domain.member.dto.response.AdminMemberResponses;
import com.jogakbo.domain.member.service.AdminMemberQueryService;
import com.jogakbo.domain.member.service.AdminMemberService;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.common.PageQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/members")
@Tag(name = "AdminMembers", description = "활성 관리자 전용 회원 조회·정지·메모 (Figma I1~I3)")
@ApiResponse(responseCode = "401", description = "AUTH401: 인증 필요")
@ApiResponse(responseCode = "403", description = "AUTH403: 활성 관리자 권한 필요")
@ApiResponse(responseCode = "400", description = "GLOBAL400 / GLOBAL400_01: 입력 오류")
public class AdminMemberController {
    private final AdminMemberQueryService query;
    private final AdminMemberService commands;

    @Operation(summary = "회원 검색·목록 (B25)", description = """
            관리자 계정을 뺀 회원을 가입 최신순으로 반환합니다. page0, size20(최대100).
            keyword는 닉네임·활동명·이메일 부분 검색(100자 이하)입니다. memberType=FAN/ARTIST는 작가 프로필 여부 기준 칩입니다.
            sanctionedOnly=true면 계정 정지 또는 작가 인증 해제가 현재 적용된 회원만 반환합니다.
            탈퇴 회원도 기록으로 보여 주며 counts.withdrawn으로 따로 셉니다. counts는 검색·필터와 관계없는 전체 탭 건수입니다.
            목록 행의 activeProjectCount(작가 진행 중 배)와 participationCount(뱃표 이력)는 Figma 목록 문구용입니다.
            """)
    @ApiResponse(responseCode = "200", description = "요청 성공", useReturnTypeSchema = true)
    @GetMapping
    public BaseResponse<AdminMemberResponses.Search> list(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @RequestParam(required = false) String keyword, @RequestParam(required = false) String memberType,
            @RequestParam(defaultValue = "false") boolean sanctionedOnly,
            @RequestParam(defaultValue = "0") String page, @RequestParam(defaultValue = "20") String size) {
        return BaseResponse.success(query.search(adminId, keyword, memberType, sanctionedOnly, PageQuery.parse(page, size)));
    }

    @Operation(summary = "회원 활동·제재 상세 (B26)", description = """
            작가: 진행 중·끝낸 배, 출항·모집 실패·내림 수, 연락 채널, 경고 수, 진행 중 배 목록.
            팬: 뱃표 이력·진행 중 수, 결제 실패 수와 가장 최근 실패, 굿즈 제안 수, 카드 브랜드·끝4자리와 USDC 지갑 요약.
            sanctions는 계정 정지·해제·기간 만료와 신고 처리의 경고·인증 해제·내림, 검토 중 신고를 최신순으로 합칩니다.
            일정·소통 후기 긍정 비율은 평가 코드 기준 미확정으로 null, 회원 대상 신고는 모델에 없어 receivedReportCount=null입니다.
            version은 정지·해제 요청의 expectedVersion으로 보냅니다. 관리자 메모는 이 관리자 API에서만 제공합니다.
            """)
    @ApiResponse(responseCode = "404", description = "MEMBER404_50: 회원 없음(관리자 계정 포함)")
    @ApiResponse(responseCode = "200", description = "요청 성공", useReturnTypeSchema = true)
    @GetMapping("/{memberId}")
    public BaseResponse<AdminMemberResponses.Detail> detail(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable Long memberId) {
        return BaseResponse.success(query.detail(adminId, memberId));
    }

    @Operation(summary = "회원 계정 정지 (B27)", description = """
            ACTIVE 회원을 DAYS_7·DAYS_30·INDEFINITE로 정지합니다. 기간제는 종료 시각이 지나면 자동으로 ACTIVE가 되고(로그인 시 즉시 확인),
            무기한은 suspendedUntil=null입니다. 모든 세션을 즉시 폐기해 기존 토큰 API·토큰 갱신·로그인이 막힙니다.
            사유는 회원 언어의 앱 알림함과 이메일로 전달합니다. 이메일은 커밋 뒤 발송하며 실패하면 기록하고 최대3회 다시 보냅니다.
            진행 중인 배·뱃표·결제는 바꾸지 않습니다(별도 운영 조치). 정지 중/탈퇴 회원, 버전 불일치는 409입니다.
            같은 Idempotency-Key·같은 요청은 처음 결과를 재사용하고, 키를 다른 요청에 쓰면 409입니다.
            """)
    @ApiResponse(responseCode = "404", description = "MEMBER404_50: 회원 없음")
    @ApiResponse(responseCode = "409", description = "MEMBER409_50: 상태·버전 충돌 또는 키 재사용")
    @ApiResponse(responseCode = "200", description = "요청 성공", useReturnTypeSchema = true)
    @PostMapping("/{memberId}/suspension")
    public BaseResponse<AdminMemberResponses.Suspended> suspend(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable Long memberId, @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody AdminMemberRequests.Suspension request) {
        return BaseResponse.success(commands.suspend(adminId, memberId, request, key));
    }

    @Operation(summary = "회원 계정 정지 해제 (B28)", description = """
            SUSPENDED 회원을 ACTIVE로 되돌립니다. 이전 세션은 되살리지 않으며 새로 로그인해야 합니다.
            I3 화면에 사유 입력이 없어 사유를 받지 않고, 관리자·시각·이전 정지 정보를 처리 기록에 남깁니다.
            작가 승인·인증 해제 상태는 바꾸지 않습니다. 탈퇴 복구는 허용하지 않습니다.
            """)
    @ApiResponse(responseCode = "404", description = "MEMBER404_50: 회원 없음")
    @ApiResponse(responseCode = "409", description = "MEMBER409_50: 정지 상태가 아니거나 버전 충돌")
    @ApiResponse(responseCode = "200", description = "요청 성공", useReturnTypeSchema = true)
    @DeleteMapping("/{memberId}/suspension")
    public BaseResponse<AdminMemberResponses.Lifted> lift(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable Long memberId, @Valid @RequestBody AdminMemberRequests.Lift request) {
        return BaseResponse.success(commands.lift(adminId, memberId, request));
    }

    @Operation(summary = "회원 관리자 메모 남기기 (B29)", description = """
            관리자끼리만 보는 메모를 기존 메모를 덮어쓰지 않고 추가합니다(1~2000자). 회원에게 알리거나 공개하지 않습니다.
            처리 기록에 남기며, 같은 Idempotency-Key·같은 내용은 같은 메모를 돌려줍니다.
            """)
    @ApiResponse(responseCode = "404", description = "MEMBER404_50: 회원 없음")
    @ApiResponse(responseCode = "409", description = "MEMBER409_50: Idempotency-Key 재사용")
    @ApiResponse(responseCode = "201", description = "메모 생성", useReturnTypeSchema = true)
    @PostMapping("/{memberId}/memos")
    @ResponseStatus(HttpStatus.CREATED)
    public BaseResponse<AdminMemberResponses.MemoCreated> memo(@Parameter(hidden = true) @AuthenticationPrincipal Long adminId,
            @PathVariable Long memberId, @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody AdminMemberRequests.Memo request) {
        return BaseResponse.success(commands.memo(adminId, memberId, request, key));
    }
}
