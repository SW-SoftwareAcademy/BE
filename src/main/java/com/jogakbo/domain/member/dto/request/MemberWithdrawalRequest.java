package com.jogakbo.domain.member.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record MemberWithdrawalRequest(
        @Schema(description = "선택한 회원 탈퇴 사유") Reason reason,
        @Schema(description = "탈퇴 사유에 덧붙일 내용") @Size(max = 200) String detail,
        @Schema(description = "탈퇴를 확인했으면 true") @NotNull @AssertTrue Boolean confirmed
) {
    public enum Reason {
        NO_WANTED_GOODS, SLOW_SHIPPING, PAYMENT_DIFFICULT, TOO_MANY_NOTIFICATIONS, OTHER
    }
}
