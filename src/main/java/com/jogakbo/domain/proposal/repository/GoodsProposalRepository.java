package com.jogakbo.domain.proposal.repository;

import com.jogakbo.domain.proposal.entity.GoodsProposal;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface GoodsProposalRepository extends Repository<GoodsProposal, Long> {
    GoodsProposal save(GoodsProposal proposal);

    @EntityGraph(attributePaths = "artist")
    Page<GoodsProposal> findAllByMemberIdOrderByCreatedAtDescIdDesc(Long memberId, Pageable page);

    long countByMemberId(Long memberId);

    @EntityGraph(attributePaths = {"member", "referencePost"})
    Page<GoodsProposal> findAllByArtistIdAndStatusInOrderByCreatedAtDescIdDesc(
            Long artistId, Collection<GoodsProposal.Status> statuses, Pageable page);

    @Query("""
            select p.status as status, count(p) as total from GoodsProposal p
            where p.artist.id = :artistId group by p.status
            """)
    List<StatusCount> countByArtistStatus(Long artistId);

    @EntityGraph(attributePaths = {"member", "referencePost"})
    Optional<GoodsProposal> findByIdAndArtistId(Long id, Long artistId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<GoodsProposal> findLockedByIdAndArtistId(Long id, Long artistId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<GoodsProposal> findLockedBySurveyIdAndArtistId(Long surveyId, Long artistId);

    @Query("select p.member.nickname from GoodsProposal p where p.surveyId = :surveyId")
    Optional<String> findProposerNicknameBySurveyId(Long surveyId);

    interface StatusCount {
        GoodsProposal.Status getStatus();
        long getTotal();
    }
}
