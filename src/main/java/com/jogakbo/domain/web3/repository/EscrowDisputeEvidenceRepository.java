package com.jogakbo.domain.web3.repository;

import com.jogakbo.domain.web3.entity.EscrowDisputeEvidence;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EscrowDisputeEvidenceRepository extends JpaRepository<EscrowDisputeEvidence, Long> {
    List<EscrowDisputeEvidence> findByParticipationId(Long participationId);

    List<EscrowDisputeEvidence> findByParticipationIdOrderById(Long participationId);

    Optional<EscrowDisputeEvidence> findByParticipationIdAndEvidenceId(Long participationId, String evidenceId);
}
