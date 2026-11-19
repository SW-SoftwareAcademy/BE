package com.jogakbo.domain.participation.repository;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;


import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ParticipationRepository extends Repository<Participation, Long> {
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

    interface StatusCount {
        ParticipationStatus getStatus();
        long getTotal();
    }
}
