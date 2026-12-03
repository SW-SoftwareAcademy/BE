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
    Optional<EscrowOrder> findByOrderId(String orderId);
    List<EscrowOrder> findByOrderIdIn(java.util.Collection<String> orderIds);
    @Query("select o.id from EscrowOrder o where o.state not in ('RELEASED','REFUNDED') and o.id > :after order by o.id")
    List<Long> findPendingIds(long after, Pageable page);

    /** 배송 도착이 확인된 지 구매확정 기간이 지난 SHIPPED 주문(현재 계약). */
    @Query("select o from EscrowOrder o where o.state = 'SHIPPED' and o.escrowAddress = :escrow and o.id > :after and exists "
            + "(select e.id from EscrowEventLog e where e.orderId = o.orderId and e.kind = 'DELIVERED' and e.confirmedAt < :before) "
            + "order by o.id")
    List<EscrowOrder> findAutoConfirmable(String escrow, java.time.LocalDateTime before, long after, Pageable page);
}
