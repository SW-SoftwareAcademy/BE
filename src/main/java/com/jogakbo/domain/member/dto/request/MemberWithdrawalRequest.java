package com.jogakbo.domain.member.dto.request;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record MemberWithdrawalRequest(
        Reason reason,
        @Size(max = 200) String detail,
        @NotNull @AssertTrue Boolean confirmed
) {
    public enum Reason {
        NO_WANTED_GOODS, SLOW_SHIPPING, PAYMENT_DIFFICULT, TOO_MANY_NOTIFICATIONS, OTHER
    }
}
