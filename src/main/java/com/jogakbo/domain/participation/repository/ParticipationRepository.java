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
    @Query("select p from Participation p where p.memberId = :memberId and " + TICKET_STATUS
            + " in :statuses and (:departed is null"
            + " or (:departed = true and " + SHIPMENT_MILESTONE + ")"
            + " or (:departed = false and not " + SHIPMENT_MILESTONE + ")) order by p.id desc")
    Page<Participation> findTicketPage(Long memberId, Collection<ParticipationStatus> statuses, Boolean departed, Pageable pageable);

    @Query("select " + TICKET_STATUS + " as status, count(p) as total, "
            + "sum(case when " + SHIPMENT_MILESTONE + " then 1 else 0 end) as departed from Participation p"
            + " where p.memberId = :memberId and " + TICKET_STATUS + " in :statuses group by " + TICKET_STATUS)
    List<TicketStatusCount> findTicketStatusCounts(Long memberId, Collection<ParticipationStatus> statuses);

    @EntityGraph(attributePaths = "project")
    List<Participation> findByMemberIdAndStatus(Long memberId, ParticipationStatus status);

    @Query("""
            select p.status as status, count(p) as total
            from Participation p where p.memberId = :memberId and p.status in :statuses group by p.status
            """)
    List<StatusCount> findStatusCounts(Long memberId, Collection<ParticipationStatus> statuses);

    long countByMemberIdAndStatusIn(Long memberId, Collection<ParticipationStatus> statuses);

    @Query("select count(p) from Participation p where p.memberId = :memberId and " + TICKET_STATUS + " in :statuses")
    long countTickets(Long memberId, Collection<ParticipationStatus> statuses);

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

    // 결제 대기 중 이번 시각에 처리할 대상(결제 완료 확인 또는 개별 기한 만료)만 조회한다.
    @Query("""
            select p from Participation p join ParticipationPayment pay on pay.participationId = p.id
            where p.project.id = :projectId and p.status = PAYMENT_PENDING
                and (pay.status = com.jogakbo.domain.participation.entity.ParticipationPayment.Status.PAID
                    or (pay.paidAt is null
                        and pay.status not in (com.jogakbo.domain.participation.entity.ParticipationPayment.Status.REFUNDED)
                        and pay.paymentDeadline <= :now))
            """)
    List<Participation> findPendingDueForAdvance(Long projectId, java.time.LocalDateTime now);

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

    interface TicketStatusCount extends StatusCount {
        long getDeparted();
    }
}
