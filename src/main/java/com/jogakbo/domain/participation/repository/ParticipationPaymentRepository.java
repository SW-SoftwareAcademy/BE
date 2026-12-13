package com.jogakbo.domain.participation.repository;

import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.PaymentMethodType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface ParticipationPaymentRepository extends Repository<ParticipationPayment, Long> {
    @Query("""
            select pay.id from ParticipationPayment pay, Participation t
            where t.id=pay.participationId and pay.id>:afterId and pay.paymentMethodType=CARD
              and pay.lastFailureCode='CARD_APPROVAL_REVIEW' and pay.paidAt is null
              and pay.status in (WAITING,ACTION_REQUIRED,FAILED)
              and pay.pgPaymentId like 'jogakbocard%'
              and t.status=PAYMENT_PENDING and t.project.status=PAYMENT
              and t.project.paymentCompletedAt is null
            order by pay.id
            """)
    List<Long> findApprovalRecoveryCandidates(long afterId, Pageable page);
    @Query("""
            select count(pay) from ParticipationPayment pay, Participation t
            where pay.participationId=t.id and t.id=:id and pay.paymentMethodType=USDC
              and pay.status in (WAITING,ACTION_REQUIRED,FAILED) and t.status=PAYMENT_PENDING
              and t.project.status=PAYMENT and t.project.paymentCompletedAt is null
              and t.project.failureDecisionPendingAt is null and pay.paymentDeadline>:now
              and t.project.paymentDeadline>:now
            """)
    long countPayableUsdc(Long id, LocalDateTime now);
    ParticipationPayment save(ParticipationPayment payment);

    Optional<ParticipationPayment> findByParticipationId(Long participationId);

    @Query("""
            select p.id as participationId, p.project.id as projectId, p.memberId as memberId,
                   pay.id as paymentId, pay.pgPaymentId as pgPaymentId, pay.status as paymentStatus, pay.paidAt as paidAt
            from ParticipationPayment pay, Participation p
            where pay.participationId = p.id and pay.id = :id and pay.paymentMethodType = CARD
            """)
    Optional<CardCheckoutReference> findCardCheckoutReference(long id);

    @Query("""
            select p.id as participationId, p.project.id as projectId, p.memberId as memberId,
                   pay.id as paymentId, pay.pgPaymentId as pgPaymentId, pay.status as paymentStatus, pay.paidAt as paidAt
            from ParticipationPayment pay, Participation p
            where pay.participationId = p.id and pay.pgPaymentId = :pgPaymentId and pay.paymentMethodType = CARD
            """)
    Optional<CardCheckoutReference> findCardCheckoutReference(String pgPaymentId);

    @Query("""
            select pay as payment, p.id as participationId, p.countryCode as countryCode, p.quantity as quantity,
                   project.id as projectId, project.title as projectTitle
            from ParticipationPayment pay, Participation p
            join p.project project
            where pay.participationId = p.id and pay.id = :paymentId and p.memberId = :memberId
                and pay.paymentMethodType = CARD and pay.status in (PAID, REFUNDED) and pay.paidAt is not null
            """)
    Optional<CardReceiptRow> findCardReceipt(long paymentId, long memberId);

    List<ParticipationPayment> findByParticipationIdIn(Collection<Long> participationIds);

    @Query("""
            select p.id as participationId, project.title as projectTitle,
                   least(pay.paymentDeadline, project.paymentDeadline) as paymentDeadline
            from ParticipationPayment pay, Participation p
            join p.project project
            where pay.participationId = p.id and p.memberId = :memberId
                and p.status = PAYMENT_PENDING and project.status = PAYMENT
                and project.paymentCompletedAt is null and pay.paidAt is null
                and pay.status in (WAITING, ACTION_REQUIRED, FAILED)
                and (pay.lastFailureCode is null or pay.lastFailureCode not in
                    ('CARD_APPROVAL_CANCELLED', 'CARD_APPROVAL_REVIEW', 'CARD_CANCELLATION_PENDING'))
                and pay.paymentDeadline > :now and project.paymentDeadline > :now
            order by paymentDeadline, p.id
            """)
    List<PendingPayment> findPendingForMember(Long memberId, LocalDateTime now, Pageable pageable);

    @Query("""
            select count(pay) from ParticipationPayment pay, Participation p
            where p.id = pay.participationId and p.project.id = :projectId and pay.status = :status
            """)
    long countInProject(Long projectId, ParticipationPayment.Status status);

    @Query("""
            select p.project.id as projectId, count(pay) as paidCount, sum(pay.itemAmount) as paidAmount
            from ParticipationPayment pay, Participation p
            where p.id = pay.participationId and p.project.id in :projectIds and pay.status = :status
            group by p.project.id
            """)
    List<ProjectPaymentCount> countInProjects(Collection<Long> projectIds, ParticipationPayment.Status status);

    @Query("""
            select coalesce(sum(pay.itemAmount), 0) as paidAmount,
                   coalesce(sum(p.quantity), 0) as paidQuantity
            from ParticipationPayment pay, Participation p
            where pay.participationId = p.id and p.project.id = :projectId
                and pay.status = com.jogakbo.domain.participation.entity.ParticipationPayment.Status.PAID
            """)
    PaidTotal findPaidTotal(Long projectId);

    @Query("""
            select distinct p.project.id from Participation p
            join ParticipationPayment pay on pay.participationId = p.id
            where p.memberId = :memberId and p.project.id in :projectIds and pay.status = PAID
                and p.status in (PAYMENT_PENDING, DEPARTURE_PENDING, PRODUCTION, SHIPPED, RECEIVED)
            """)
    Set<Long> findPaidProjectIds(Long memberId, Collection<Long> projectIds);

    @Query("""
            select pay.paymentMethodType as method, sum(pay.totalAmount) as total
            from ParticipationPayment pay, Participation p
            where p.id = pay.participationId and p.project.id = :projectId and pay.status = PAID
            group by pay.paymentMethodType
            """)
    List<MethodTotal> findStudioPaidTotals(Long projectId);

    interface MethodTotal {
        PaymentMethodType getMethod();
        long getTotal();
    }

    interface PendingPayment {
        Long getParticipationId();
        String getProjectTitle();
        LocalDateTime getPaymentDeadline();
    }

    interface CardCheckoutReference {
        long getParticipationId();
        long getProjectId();
        long getMemberId();
        long getPaymentId();
        String getPgPaymentId();
        ParticipationPayment.Status getPaymentStatus();
        LocalDateTime getPaidAt();
    }

    interface CardReceiptRow {
        ParticipationPayment getPayment();
        long getParticipationId();
        String getCountryCode();
        int getQuantity();
        long getProjectId();
        String getProjectTitle();
    }

    @Query("select count(pay) from ParticipationPayment pay, Participation t, ProjectCountry c "
            + "where t.id = pay.participationId and t.project.id = :projectId and t.memberId = :memberId "
            + "and pay.status = PAID and c.projectId = :projectId and c.countryCode = t.countryCode and c.shippedAt is not null")
    long countShippedPaidTickets(Long projectId, Long memberId);

    @Query("select count(pay) from ParticipationPayment pay, Participation t "
            + "where t.id = pay.participationId and t.project.id = :projectId and t.memberId = :memberId "
            + "and (pay.status in (PAID, REFUNDED) or pay.paidAt is not null) and not exists (select c.id from ProjectCountry c "
            + "where c.projectId = :projectId and c.countryCode = t.countryCode and c.shippedAt is not null)")
    long countUnshippedPaidTickets(Long projectId, Long memberId);

    interface PaidTotal {
        long getPaidAmount();
        long getPaidQuantity();
    }

    interface ProjectPaymentCount {
        Long getProjectId();
        long getPaidCount();
        long getPaidAmount();
    }
}
