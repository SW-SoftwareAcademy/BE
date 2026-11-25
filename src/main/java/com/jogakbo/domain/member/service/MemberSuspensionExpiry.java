package com.jogakbo.domain.member.service;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberSanction;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.member.repository.MemberSanctionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

/**
 * 기간제 정지의 종료 시각이 지나면 ACTIVE로 복구한다. 로그인 시점에도 즉시 확인해 스케줄 지연 동안 막히지 않게 한다.
 * 이전 세션은 정지 때 폐기했으므로 되살리지 않는다. 무기한 정지(종료 시각 null)는 자동 복구하지 않는다.
 */
@Slf4j
@Component
public class MemberSuspensionExpiry {
    private final MemberRepository members;
    private final MemberSanctionRepository sanctions;
    private final TransactionTemplate transaction;

    public MemberSuspensionExpiry(MemberRepository members, MemberSanctionRepository sanctions, PlatformTransactionManager manager) {
        this.members = members;
        this.sanctions = sanctions;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** 호출자가 회원 행 잠금을 잡은 상태여야 한다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean restoreIfExpired(Member lockedMember) {
        LocalDateTime now = LocalDateTime.now();
        if (!lockedMember.suspensionExpired(now)) return false;
        LocalDateTime until = lockedMember.getSuspendedUntil();
        lockedMember.liftSuspension();
        sanctions.save(MemberSanction.lifted(lockedMember.getId(), MemberSanction.Type.SUSPENSION_EXPIRED, null, until, now));
        return true;
    }

    @Scheduled(initialDelayString = "${app.member-suspension.expiry-delay-ms:60000}",
            fixedDelayString = "${app.member-suspension.expiry-delay-ms:60000}")
    public void restoreExpired() {
        try {
            var ids = members.findExpiredSuspensionIds(LocalDateTime.now(), PageRequest.of(0, 100));
            for (Long id : ids) {
                transaction.executeWithoutResult(status -> members.findLockedById(id).ifPresent(this::restoreIfExpired));
            }
        } catch (RuntimeException exception) {
            log.warn("기간 만료 정지 복구 실패");
        }
    }
}
