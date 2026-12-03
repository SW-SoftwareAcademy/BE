package com.jogakbo.domain.web3.repository;
import com.jogakbo.domain.web3.entity.EscrowOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;
import java.util.List;
import java.util.Optional;

public interface EscrowOrderRepository extends JpaRepository<EscrowOrder, Long> {
    Optional<EscrowOrder> findByParticipationId(Long participationId);
    List<EscrowOrder> findByProjectId(Long projectId);
    List<EscrowOrder> findByOrderIdIn(java.util.Collection<String> orderIds);
    @Query("select o.id from EscrowOrder o where o.state not in ('RELEASED','REFUNDED') and o.id > :after order by o.id")
    List<Long> findPendingIds(long after, Pageable page);
}
