package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.PaymentRefund;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.PaymentRefundRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.report.repository.ModerationRefundWorkRepository;
import com.jogakbo.global.exception.CustomException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 카드 자동 환불 실행. 점유 → PG 전액 취소 요청 → PG 조회로 확인 → 결과 기록 순서이며 PG 호출은 트랜잭션 밖에서 한다.
 * 같은 환불 건은 항상 같은 Idempotency-Key로 취소를 요청하므로 재시도해도 이중 취소되지 않는다.
 * 취소가 확인되지 않으면 최대 3회(즉시, 5분, 30분 뒤) 시도한 뒤 관리자 처리(ACTION_REQUIRED)로 넘긴다.
 */
@Component
@Slf4j
public class PaymentRefundProcessor {
    private static final String CANCEL_REASON = "공동제작 환불";
    /** DB 시각 정밀도(초 단위 반올림 등) 때문에 방금 만든 건이 미래로 보이지 않도록 허용하는 오차. 재시도 간격(분)에 비해 무시할 만하다. */
    private static final java.time.Duration DUE_TOLERANCE = java.time.Duration.ofSeconds(1);
    private final PaymentRefundRepository refunds;
    private final ParticipationPaymentRepository payments;
    private final ModerationRefundWorkRepository works;
    private final PaymentRefundService service;
    private final PortOneCheckoutClient portOne;
    private final CardCheckoutService checkout;
    private final EntityManager em;
    private final TransactionTemplate transactions;
    private final boolean processLegacyPolicyPending;

    PaymentRefundProcessor(PaymentRefundRepository refunds, ParticipationPaymentRepository payments,
                           ModerationRefundWorkRepository works, PaymentRefundService service, PortOneCheckoutClient portOne,
                           CardCheckoutService checkout, EntityManager em, PlatformTransactionManager transactionManager,
                           @Value("${app.refunds.process-legacy-policy-pending:false}") boolean processLegacyPolicyPending) {
        this.refunds = refunds;
        this.payments = payments;
        this.works = works;
        this.service = service;
        this.portOne = portOne;
        this.checkout = checkout;
        this.em = em;
        this.processLegacyPolicyPending = processLegacyPolicyPending;
        transactions = new TransactionTemplate(transactionManager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** 기한이 된 대기 건을 처리한다. 처리한 건수를 돌려준다. */
    public int processDue() {
        if (processLegacyPolicyPending) openLegacyPolicyPending();
        List<Long> due = refunds.findDue(LocalDateTime.now().plus(DUE_TOLERANCE), PageRequest.of(0, 50));
        for (Long id : due) {
            try {
                process(id);
            } catch (RuntimeException exception) {
                log.error("카드 자동 환불 처리 실패. refundId={}", id, exception);
            }
        }
        return due.size();
    }

    /**
     * 환불 정책 확정 전(POLICY_PENDING)에 내려간 공동제작을 새 정책으로 환불 대상에 올린다.
     * 실제 돈이 나가므로 기본값은 꺼져 있고 app.refunds.process-legacy-policy-pending=true일 때만 실행한다.
     */
    void openLegacyPolicyPending() {
        var projectIds = em.createQuery("select w.projectId from ModerationRefundWork w where w.status = :pending", Long.class)
                .setParameter("pending", PaymentRefundService.POLICY_PENDING).getResultList();
        for (Long projectId : projectIds) {
            transactions.executeWithoutResult(status -> {
                Project project = em.find(Project.class, projectId, LockModeType.PESSIMISTIC_WRITE);
                if (project == null || project.getStatus() != ProjectStatus.TAKEN_DOWN) return;
                var work = works.findByProjectId(projectId).orElse(null);
                if (work == null || !PaymentRefundService.POLICY_PENDING.equals(work.getStatus())) return;
                service.openForTakedown(project, LocalDateTime.now());
            });
        }
    }

    public void process(long refundId) {
        Claim claim = transactions.execute(status -> claim(refundId));
        if (claim == null) return;
        String error = null;
        String message = null;
        boolean retryable = true;
        try {
            portOne.cancelForRefund(claim.pgPaymentId(), claim.storeId(), claim.amountMinor(), "refund-" + refundId, CANCEL_REASON);
        } catch (PortOneCheckoutClient.RefundRejected rejected) {
            error = "PG_CANCEL_REJECTED_" + rejected.status;
            message = "결제 대행사가 취소 요청을 거절했어요.";
            retryable = rejected.status >= 500 || rejected.status == 409 || rejected.status == 429;
        } catch (CustomException unavailable) {
            error = "PG_UNAVAILABLE";
            message = "결제 대행사 응답을 확인하지 못했어요.";
        }
        try {
            checkout.synchronizeRefund(claim.pgPaymentId());
        } catch (RuntimeException lookupFailed) {
            if (error == null) {
                error = "PG_LOOKUP_UNAVAILABLE";
                message = "취소 결과를 결제 대행사에서 확인하지 못했어요.";
            }
        }
        String code = error == null ? "CANCEL_NOT_CONFIRMED" : error;
        String text = message == null ? "취소 요청 후 환불 완료를 아직 확인하지 못했어요." : message;
        boolean retry = retryable;
        transactions.executeWithoutResult(status -> finish(refundId, code, text, retry));
    }

    private Claim claim(long refundId) {
        LocalDateTime now = LocalDateTime.now();
        PaymentRefund refund = refunds.findLocked(refundId).orElse(null);
        if (refund == null || refund.status() != PaymentRefund.Status.PENDING
                || refund.getNextAttemptAt() == null || refund.getNextAttemptAt().isAfter(now.plus(DUE_TOLERANCE))) {
            return null;
        }
        ParticipationPayment payment = java.util.Optional.ofNullable(em.find(ParticipationPayment.class, refund.getPaymentId())).orElseThrow();
        if (payment.getStatus() == ParticipationPayment.Status.REFUNDED) {
            complete(refund, now);
            return null;
        }
        if (payment.getStatus() != ParticipationPayment.Status.PAID || !CardCheckoutService.refundableCardOrder(payment.getPgPaymentId())) {
            refund.recordFailure("CARD_REFUND_UNAVAILABLE", "카드 주문 정보가 없어 자동으로 환불할 수 없어요. 계좌로 환불해 주세요.", false, now);
            service.refreshProject(refund.getProjectId());
            return null;
        }
        refund.claim(now, now.plusMinutes(2));
        return new Claim(payment.getPgPaymentId(), payment.getCheckoutStoreId(), payment.checkoutAmountMinor());
    }

    private void finish(long refundId, String code, String message, boolean retryable) {
        LocalDateTime now = LocalDateTime.now();
        PaymentRefund refund = refunds.findLocked(refundId).orElseThrow();
        if (refund.status() != PaymentRefund.Status.PENDING) return;
        ParticipationPayment payment = java.util.Optional.ofNullable(em.find(ParticipationPayment.class, refund.getPaymentId())).orElseThrow();
        if (payment.getStatus() == ParticipationPayment.Status.REFUNDED) {
            complete(refund, now);
            return;
        }
        refund.recordFailure(code, message, retryable, now);
        service.refreshProject(refund.getProjectId());
    }

    private void complete(PaymentRefund refund, LocalDateTime now) {
        refund.completeByCard(now);
        service.refreshProject(refund.getProjectId());
        service.notifyFan(refund, "COMPLETED");
    }

    private record Claim(String pgPaymentId, String storeId, int amountMinor) {}
}
