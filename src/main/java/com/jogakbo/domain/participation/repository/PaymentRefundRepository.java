package com.jogakbo.domain.participation.repository;

import com.jogakbo.domain.participation.entity.PaymentRefund;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentRefundRepository extends JpaRepository<PaymentRefund, Long> {
    Optional<PaymentRefund> findByPaymentId(Long paymentId);

    Optional<PaymentRefund> findByParticipationId(Long participationId);

    List<PaymentRefund> findByProjectId(Long projectId);

    List<PaymentRefund> findByPaymentIdIn(Collection<Long> paymentIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PaymentRefund r where r.id = :id")
    Optional<PaymentRefund> findLocked(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PaymentRefund r where r.paymentId = :paymentId")
    Optional<PaymentRefund> findLockedByPaymentId(Long paymentId);

    @Query("""
            select r.id from PaymentRefund r
            where r.status = 'PENDING' and r.nextAttemptAt is not null and r.nextAttemptAt <= :now
            order by r.nextAttemptAt, r.id
            """)
    List<Long> findDue(LocalDateTime now, Pageable page);
}
