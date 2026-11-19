package com.jogakbo.domain.participation.repository;

import com.jogakbo.domain.participation.entity.ParticipationPayment;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ParticipationPaymentRepository extends Repository<ParticipationPayment, Long> {
    ParticipationPayment save(ParticipationPayment payment);

    Optional<ParticipationPayment> findByParticipationId(Long participationId);

    List<ParticipationPayment> findByParticipationIdIn(Collection<Long> participationIds);

    @Query("""
            select count(pay) from ParticipationPayment pay, Participation p
            where p.id = pay.participationId and p.project.id = :projectId and pay.status = :status
            """)
    long countInProject(Long projectId, ParticipationPayment.Status status);

    @Query("""
            select p.project.id as projectId, count(pay) as paidCount from ParticipationPayment pay, Participation p
            where p.id = pay.participationId and p.project.id in :projectIds and pay.status = :status
            group by p.project.id
            """)
    List<ProjectPaymentCount> countInProjects(Collection<Long> projectIds, ParticipationPayment.Status status);

    @Query("""
            select coalesce(sum(pay.itemAmount), 0) as paidAmount,
                   coalesce(sum(p.quantity), 0) as paidQuantity
            from ParticipationPayment pay, Participation p
            where pay.participationId = p.id and p.project.id = :projectId
                and pay.status = com.jogakbo.domain.participation.entity.ParticipationPayment.Status.PAID
            """)
    PaidTotal findPaidTotal(Long projectId);

    interface PaidTotal {
        long getPaidAmount();
        long getPaidQuantity();
    }

    interface ProjectPaymentCount {
        Long getProjectId();
        long getPaidCount();
    }
}
