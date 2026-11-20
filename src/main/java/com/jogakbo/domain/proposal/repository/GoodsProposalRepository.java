package com.jogakbo.domain.proposal.repository;

import com.jogakbo.domain.proposal.entity.GoodsProposal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

public interface GoodsProposalRepository extends Repository<GoodsProposal, Long> {
    GoodsProposal save(GoodsProposal proposal);

    @EntityGraph(attributePaths = "artist")
    Page<GoodsProposal> findAllByMemberIdOrderByCreatedAtDescIdDesc(Long memberId, Pageable page);

    long countByMemberId(Long memberId);
}
