package com.jogakbo.domain.web3.repository;

import com.jogakbo.domain.web3.entity.EscrowOperatorRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EscrowOperatorRecordRepository extends JpaRepository<EscrowOperatorRecord, Long> {
    List<EscrowOperatorRecord> findByParticipationIdOrderById(Long participationId);
}
