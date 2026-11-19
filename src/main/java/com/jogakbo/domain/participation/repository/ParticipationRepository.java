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

    Participation save(Participation participation);

    @EntityGraph(attributePaths = {"project", "project.artist"})
    Optional<Participation> findByIdAndMemberId(Long id, Long memberId);

    @Query("select p.project.id from Participation p where p.id = :id and p.memberId = :memberId")
    Optional<Long> findOwnedProjectId(Long id, Long memberId);

    Optional<Participation> findFirstByMemberIdAndProjectIdAndStatusInOrderByIdDesc(
            Long memberId, Long projectId, Collection<ParticipationStatus> statuses);

    @EntityGraph(attributePaths = {"project", "project.artist"})
    Page<Participation> findByMemberIdAndStatusInOrderByIdDesc(
            Long memberId, Collection<ParticipationStatus> statuses, Pageable pageable);

    @EntityGraph(attributePaths = "project")
    List<Participation> findByMemberIdAndStatus(Long memberId, ParticipationStatus status);

    @Query("""
            select p.status as status, count(p) as total
            from Participation p where p.memberId = :memberId and p.status in :statuses group by p.status
            """)
    List<StatusCount> findStatusCounts(Long memberId, Collection<ParticipationStatus> statuses);

    long countByMemberIdAndStatusIn(Long memberId, Collection<ParticipationStatus> statuses);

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
}
