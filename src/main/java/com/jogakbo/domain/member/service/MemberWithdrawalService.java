package com.jogakbo.domain.member.service;

import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.dto.response.MemberWithdrawalCheck;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.exception.MemberErrorCode;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.entity.ParticipationWallet;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.participation.repository.ParticipationWalletRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.EnumMap;

@Service
@RequiredArgsConstructor
public class MemberWithdrawalService {
    private final MemberAccess members;
    private final ParticipationRepository participations;
    private final ParticipationWalletRepository wallets;
    private final SessionService sessions;

    @Transactional(readOnly = true)
    public MemberWithdrawalCheck check(Long memberId) {
        members.findFan(memberId);
        Eligibility eligibility = evaluate(memberId);
        return new MemberWithdrawalCheck(eligibility.rejection() == null, eligibility.blockers());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void withdraw(Long memberId) {
        Member member = members.lockFan(memberId);
        Eligibility eligibility = evaluate(memberId);
        if (eligibility.rejection() != null) {
            throw new CustomException(eligibility.rejection());
        }
        member.withdraw();
        sessions.revokeAll(member);
    }

    private Eligibility evaluate(Long memberId) {
        var counts = new EnumMap<ParticipationStatus, Long>(ParticipationStatus.class);
        participations.findStatusCounts(memberId, ParticipationStatus.ACTIVE)
                .forEach(row -> counts.put(row.getStatus(), row.getTotal()));

        long pendingPayment = counts.getOrDefault(ParticipationStatus.PAYMENT_PENDING, 0L);
        long boarding = counts.getOrDefault(ParticipationStatus.BOARDING, 0L)
                + counts.getOrDefault(ParticipationStatus.WAITING, 0L);
        long inProgress = counts.getOrDefault(ParticipationStatus.DEPARTURE_PENDING, 0L)
                + counts.getOrDefault(ParticipationStatus.PRODUCTION, 0L)
                + counts.getOrDefault(ParticipationStatus.SHIPPED, 0L);
        BigDecimal balance = wallets.findByMemberId(memberId)
                .map(ParticipationWallet::getBalanceUsdc)
                .orElse(BigDecimal.ZERO);
        var blockers = new MemberWithdrawalCheck.Blockers(pendingPayment, boarding, inProgress,
                balance.stripTrailingZeros().toPlainString());

        MemberErrorCode rejection = null;
        if (!counts.isEmpty()) {
            rejection = MemberErrorCode.WITHDRAWAL_BLOCKED_BY_TICKETS;
        } else if (balance.signum() > 0) {
            rejection = MemberErrorCode.WITHDRAWAL_BLOCKED_BY_BALANCE;
        }
        return new Eligibility(blockers, rejection);
    }

    private record Eligibility(MemberWithdrawalCheck.Blockers blockers, MemberErrorCode rejection) {}
}
