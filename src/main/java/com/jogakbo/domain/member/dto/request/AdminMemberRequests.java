package com.jogakbo.domain.member.dto.request;

import com.jogakbo.domain.member.entity.MemberSanction;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class AdminMemberRequests {
    private AdminMemberRequests() {}

    public record Suspension(
            @Schema(description = "정지 기간. DAYS_7/DAYS_30/INDEFINITE(계속)", example = "DAYS_30")
            @NotNull MemberSanction.Duration duration,
            @Schema(description = "정지 사유 1~500자. 회원에게 앱 알림·이메일로 그대로 전달됩니다.", example = "발송 지연과 연락 두절이 반복돼요.")
            @NotBlank @Size(max = 500) String reason,
            @Schema(description = "회원 상세에서 받은 version", example = "0")
            @NotNull @PositiveOrZero Long expectedVersion
    ) {}

    public record Lift(
            @Schema(description = "회원 상세에서 받은 version", example = "1")
            @NotNull @PositiveOrZero Long expectedVersion
    ) {}

    public record Memo(
            @Schema(description = "관리자끼리만 보는 메모 1~2000자", example = "11월 17일 문의 확인 · 48시간 뒤 다시 확인")
            @NotBlank @Size(max = 2000) String content
    ) {}
}
