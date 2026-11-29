package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.notification.entity.Notification;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.PaymentRefund;
import com.jogakbo.domain.participation.repository.PaymentRefundRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.report.repository.ModerationRefundWorkRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 환불 대상 확정과 진행 요약(REFUND-FLOW-20261125).
 * 내림: 아직 발송하지 않은 나라의 PAID 결제 전액. 결제 미달 실패 확정: PAID 결제 전액.
 * 호출자는 프로젝트 쓰기 잠금을 잡은 트랜잭션 안에서 부른다. 실제 PG 취소는 커밋 뒤 {@link PaymentRefundProcessor}가 한다.
 */
@Service
@RequiredArgsConstructor
public class PaymentRefundService {
    public static final String NO_REFUND = "NO_REFUND";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String ACTION_REQUIRED = "ACTION_REQUIRED";
    public static final String INTEGRATION_PENDING = "INTEGRATION_PENDING";
    public static final String COMPLETED = "COMPLETED";
    public static final String POLICY_PENDING = "POLICY_PENDING";

    private final PaymentRefundRepository refunds;
    private final ModerationRefundWorkRepository works;
    private final MemberRepository members;
    private final NotificationPublisher notifications;
    private final EntityManager em;

    public Summary openForTakedown(Project lockedProject, LocalDateTime now) {
        var rows = em.createQuery("""
                        select pay, t from ParticipationPayment pay, Participation t
                        where t.id = pay.participationId and t.project.id = :id and pay.status = :paid
                          and not exists (select c.id from ProjectCountry c where c.projectId = :id
                                          and c.countryCode = t.countryCode and c.shippedAt is not null)
                        order by pay.id
                        """, Object[].class)
                .setParameter("id", lockedProject.getId()).setParameter("paid", ParticipationPayment.Status.PAID).getResultList();
        return open(lockedProject.getId(), rows, PaymentRefund.Reason.TAKEDOWN, now);
    }

    public Summary openForPaymentFailure(Project lockedProject, LocalDateTime now) {
        var rows = em.createQuery("""
                        select pay, t from ParticipationPayment pay, Participation t
                        where t.id = pay.participationId and t.project.id = :id and pay.status = :paid order by pay.id
                        """, Object[].class)
                .setParameter("id", lockedProject.getId()).setParameter("paid", ParticipationPayment.Status.PAID).getResultList();
        return open(lockedProject.getId(), rows, PaymentRefund.Reason.PAYMENT_INCOMPLETE, now);
    }

    private Summary open(Long projectId, List<Object[]> rows, PaymentRefund.Reason reason, LocalDateTime now) {
        int card = 0;
        int usdc = 0;
        for (Object[] row : rows) {
            var payment = (ParticipationPayment) row[0];
            var ticket = (Participation) row[1];
            if (refunds.findByPaymentId(payment.getId()).isPresent()) continue;
            var refund = refunds.save(PaymentRefund.open(payment, ticket, reason, now));
            if (refund.status() == PaymentRefund.Status.PENDING) card++; else usdc++;
        }
        String status = projectStatus(projectId);
        works.findByProjectId(projectId).ifPresent(work -> work.updateStatus(status));
        return new Summary(status, card + usdc, card, usdc);
    }

    /** 환불 건이 바뀐 뒤 프로젝트 요약을 다시 계산해 내림 작업 상태에 맞춘다. 환불 건이 없는 옛 POLICY_PENDING 작업은 그대로 둔다. */
    public String refreshProject(Long projectId) {
        String status = projectStatus(projectId);
        if (!NO_REFUND.equals(status)) works.findByProjectId(projectId).ifPresent(work -> work.updateStatus(status));
        return status;
    }

    public String projectStatus(Long projectId) {
        var rows = refunds.findByProjectId(projectId);
        if (rows.isEmpty()) return NO_REFUND;
        if (rows.stream().anyMatch(r -> r.status() == PaymentRefund.Status.ACTION_REQUIRED
                || r.status() == PaymentRefund.Status.ACCOUNT_REQUESTED || r.status() == PaymentRefund.Status.ACCOUNT_SUBMITTED)) {
            return ACTION_REQUIRED;
        }
        if (rows.stream().anyMatch(r -> r.status() == PaymentRefund.Status.PENDING)) return IN_PROGRESS;
        if (rows.stream().anyMatch(r -> r.status() == PaymentRefund.Status.INTEGRATION_PENDING)) return INTEGRATION_PENDING;
        return COMPLETED;
    }

    /** 팬 알림. 탈퇴·정지·관리자 계정에는 보내지 않는다. 저장한 알림 ID를 돌려준다. */
    Long notifyFan(PaymentRefund refund, String event) {
        var member = members.findById(refund.getMemberId());
        if (member.isEmpty() || member.get().getStatus() != MemberStatus.ACTIVE || member.get().getRole() != MemberRole.USER) {
            return null;
        }
        return notifications.publish(refund.getMemberId(), new NotificationPublisher.Notice(Notification.Type.REFUND_NOTICE,
                Notification.TargetType.PARTICIPATION, refund.getParticipationId(), NotificationPublisher.PushPreference.PAYMENT, null),
                lang -> RefundMessages.text(lang, event));
    }

    /** 검증한 체인 환불을 프로젝트 잠금 트랜잭션에서 반영한다. */
    @org.springframework.transaction.annotation.Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void completeEscrow(ParticipationPayment payment, com.jogakbo.domain.participation.entity.Participation ticket,
                               LocalDateTime at, LocalDateTime now) {
        var refund = refunds.findByPaymentId(payment.getId()).orElseGet(() -> refunds.save(
                PaymentRefund.open(payment, ticket, PaymentRefund.Reason.ESCROW_REFUND, now)));
        if (refund.status() == PaymentRefund.Status.COMPLETED) throw new IllegalStateException("Refund already completed by another operation");
        refund.completeByEscrow(at, now);
        payment.recordEscrowRefund(at, now);
        if (!com.jogakbo.domain.participation.entity.ParticipationStatus.PAST.contains(ticket.getStatus())) {
            ticket.close(com.jogakbo.domain.participation.entity.ParticipationStatus.CANCELLED,
                    com.jogakbo.domain.participation.entity.Participation.ClosureReason.ESCROW_REFUND, at);
        }
        refreshProject(ticket.getProject().getId());
        notifyFan(refund, "COMPLETED");
    }

    public record Summary(String status, int payments, int card, int usdc) {
        public Map<String, Object> asMap() {
            return Map.of("status", status, "payments", payments, "card", card, "usdc", usdc);
        }
    }
}
