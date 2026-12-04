package com.jogakbo.domain.web3.repository;
import com.jogakbo.domain.web3.entity.EscrowEventLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface EscrowEventRepository extends JpaRepository<EscrowEventLog, Long> {
    boolean existsByTxHashAndLogIndex(String txHash, long logIndex);
    boolean existsByOrderIdAndKind(String orderId, String kind);
    java.util.Optional<EscrowEventLog> findByTxHashAndLogIndex(String txHash,long logIndex);
    List<EscrowEventLog> findByOrderIdOrderByBlockNumberAscLogIndexAsc(String orderId);
    List<EscrowEventLog> findByTxHashIn(java.util.Collection<String> txHashes);
}
