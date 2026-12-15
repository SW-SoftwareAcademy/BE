package com.jogakbo.domain.participation.repository;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;


import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.time.LocalDateTime;

public interface ParticipationRepository extends Repository<Participation, Long> {
    @Query("select p.memberId from Participation p where p.id=:id")
    Optional<Long> findMemberIdById(Long id);
    String PAID_SHIPMENT_ELIGIBILITY = """
            pay.status = PAID and p.status in (DEPARTURE_PENDING, PRODUCTION, SHIPPED, RECEIVED)
            """;

    String TICKET_STATUS = """
            (case when p.project.failureDecisionPendingAt is null then p.status
                when p.status in (BOARDING, DEPARTURE_PENDING) then com.jogakbo.domain.participation.entity.ParticipationStatus.RECRUIT_FAILED
                when p.status = PAYMENT_PENDING then com.jogakbo.domain.participation.entity.ParticipationStatus.EXPIRED
                when p.status = WAITING then com.jogakbo.domain.participation.entity.ParticipationStatus.WAITING_ENDED
                else p.status end)
            """;

    String VISIBLE_TICKET_STATUS = """
            (case when p.status = PAYMENT_PENDING and p.project.failureDecisionPendingAt is null
                and exists (select pay.id from ParticipationPayment pay where pay.participationId=p.id
                    and pay.paidAt is null and pay.status in (WAITING, ACTION_REQUIRED, FAILED, EXPIRED)
                    and (pay.lastFailureCode is null or pay.lastFailureCode not in ('CARD_APPROVAL_REVIEW','CARD_CANCELLATION_PENDING'))
                    and (pay.paymentDeadline <= :now or p.project.paymentDeadline <= :now))
                then com.jogakbo.domain.participation.entity.ParticipationStatus.EXPIRED
                else """ + TICKET_STATUS + " end)";

    String SHIPMENT_MILESTONE = """
            (p.status = SHIPPED or (p.project.productionCompletedAt is not null and exists (
                select 1 from ParticipationPayment pay where pay.participationId = p.id and pay.status = PAID)))
            """;

    Participation save(Participation participation);

    @EntityGraph(attributePaths = {"project", "project.artist"})
    Optional<Participation> findByIdAndMemberId(Long id, Long memberId);

    @Query("select p.project.id from Participation p where p.id = :id and p.memberId = :memberId")
    Optional<Long> findOwnedProjectId(Long id, Long memberId);

    Optional<Participation> findFirstByMemberIdAndProjectIdAndStatusInOrderByIdDesc(
            Long memberId, Long projectId, Collection<ParticipationStatus> statuses);

    List<Participation> findAllByMemberIdAndProjectIdInAndStatusInOrderByIdDesc(
            Long memberId, Collection<Long> projectIds, Collection<ParticipationStatus> statuses);

    @EntityGraph(attributePaths = {"project", "project.artist"})
    @Query("select p from Participation p where p.memberId = :memberId and " + VISIBLE_TICKET_STATUS
            + " in :statuses and (:departed is null"
            + " or (:departed = true and " + SHIPMENT_MILESTONE + ")"
            + " or (:departed = false and not " + SHIPMENT_MILESTONE + ")) order by p.id desc")
    Page<Participation> findTicketPage(Long memberId, Collection<ParticipationStatus> statuses, Boolean departed, LocalDateTime now, Pageable pageable);

    /**
     * One row per ticket. The display status contains a correlated subquery and a bind parameter, which
     * MySQL ONLY_FULL_GROUP_BY cannot match between SELECT and GROUP BY, so the caller aggregates in Java.
     */
    @Query("select " + VISIBLE_TICKET_STATUS + " as status, "
            + "(case when " + SHIPMENT_MILESTONE + " then 1 else 0 end) as departed from Participation p"
            + " where p.memberId = :memberId and " + VISIBLE_TICKET_STATUS + " in :statuses")
    List<TicketStatusRow> findTicketStatusRows(Long memberId, Collection<ParticipationStatus> statuses, LocalDateTime now);

    @EntityGraph(attributePaths = "project")
    List<Participation> findByMemberIdAndStatus(Long memberId, ParticipationStatus status);

    @Query("""
            select p.status as status, count(p) as total
            from Participation p where p.memberId = :memberId and p.status in :statuses group by p.status
            """)
    List<StatusCount> findStatusCounts(Long memberId, Collection<ParticipationStatus> statuses);

    long countByMemberIdAndStatusIn(Long memberId, Collection<ParticipationStatus> statuses);

    @Query("select count(p) from Participation p where p.memberId = :memberId and " + VISIBLE_TICKET_STATUS + " in :statuses")
    long countTickets(Long memberId, Collection<ParticipationStatus> statuses, LocalDateTime now);

    long countByProjectIdAndStatus(Long projectId, ParticipationStatus status);

    long countByProjectIdAndCountryCodeAndStatus(Long projectId, String countryCode, ParticipationStatus status);

    Optional<Participation> findFirstByProjectIdAndCountryCodeAndStatusOrderByWaitingNumberAsc(
            Long projectId, String countryCode, ParticipationStatus status);

    @Query("select coalesce(max(p.boardingNumber), 0) from Participation p where p.project.id = :projectId")
    int lastBoardingNumber(Long projectId);

    @Query("""
            select coalesce(max(p.waitingNumber), 0) from Participation p
            where p.project.id = :projectId and p.countryCode = :countryCode
            """)
    int lastWaitingNumber(Long projectId, String countryCode);

    List<Participation> findByProjectIdAndStatus(Long projectId, ParticipationStatus status);

    List<Participation> findByProjectIdAndStatusIn(Long projectId, Collection<ParticipationStatus> statuses);

    @Query("""
            select p from Participation p join ParticipationPayment pay on pay.participationId = p.id
            where p.project.id = :projectId and
            """ + PAID_SHIPMENT_ELIGIBILITY + """
            order by p.id
            """)
    List<Participation> findPaidShipmentTickets(Long projectId);

    @Query("""
            select distinct p.project.id from Participation p
            join ParticipationPayment pay on pay.participationId = p.id
            where p.project.id in :projectIds and
            """ + PAID_SHIPMENT_ELIGIBILITY + """
                and exists (
                    select 1 from ProjectCountry c where c.projectId = p.project.id
                        and c.countryCode = p.countryCode and c.shippedAt is null
                )
            """)
    Set<Long> findProjectIdsWithPendingPaidShipments(Collection<Long> projectIds);

    @Query("""
            select p.id as participationId, m.nickname as nickname, p.countryCode as countryCode,
                   p.quantity as quantity, p.boardedAt as boardedAt, p.type as type, p.status as status,
                   pay.status as paymentStatus
            from Participation p join Member m on m.id = p.memberId
                 left join ParticipationPayment pay on pay.participationId = p.id
            where p.project.id = :projectId and
                  (:filter = 'ALL' or (:filter = 'PAID' and pay.status = PAID)
                   or (:filter = 'PENDING' and p.status = PAYMENT_PENDING and pay.status in (WAITING, ACTION_REQUIRED, FAILED)))
            order by p.boardedAt asc, p.id asc
            """)
    Page<StudioParticipant> findStudioParticipants(Long projectId, String filter, Pageable pageable);

    @Query("""
            select p from Participation p join ParticipationPayment pay on pay.participationId = p.id
            where p.project.id = :projectId and p.status = PAYMENT_PENDING
              and pay.status in (WAITING, ACTION_REQUIRED, FAILED)
            order by p.id
            """)
    List<Participation> findStudioPendingTickets(Long projectId);

    interface StudioParticipant {
        Long getParticipationId();
        String getNickname();
        String getCountryCode();
        int getQuantity();
        LocalDateTime getBoardedAt();
        Participation.Type getType();
        ParticipationStatus getStatus();
        ParticipationPayment.Status getPaymentStatus();
    }

    interface StatusCount {
        ParticipationStatus getStatus();
        long getTotal();
    }

    interface TicketStatusRow {
        ParticipationStatus getStatus();
        int getDeparted();
    }
}
