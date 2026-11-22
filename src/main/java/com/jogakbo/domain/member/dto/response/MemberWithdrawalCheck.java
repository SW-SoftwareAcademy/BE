package com.jogakbo.domain.member.dto.response;

public record MemberWithdrawalCheck(boolean withdrawable, Blockers blockers) {
    public record Blockers(long pendingPaymentCount, long boardingCount, long inProgressCount, String walletBalanceUsdc) {}
}
