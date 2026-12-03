package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FundingLifecycleService {
    private final ProjectRepository projects;
    private final ProjectCountryRepository countries;
    private final ParticipationRepository tickets;
    private final TicketPaymentOpening paymentOpening;
    private final PaymentLifecycleService paymentLifecycle;
    private final PaymentRefundService refunds;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void advance(long projectId) {
        advance(projectId, LocalDateTime::now);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void advance(long projectId, LocalDateTime now) {
        advance(projectId, () -> now);
    }

    private void advance(long projectId, Supplier<LocalDateTime> currentTime) {
        Project project = projects.findLockedByIdAndStatusIn(projectId,
                Set.of(ProjectStatus.RECRUITING, ProjectStatus.PAYMENT)).orElse(null);
        if (project == null) {
            return;
        }
        advanceLocked(project, currentTime.get());
    }

    public void advanceLocked(Project project, LocalDateTime now) {
        if (project.getStatus() == ProjectStatus.RECRUITING && !now.isBefore(project.getFundingEndAt())) {
            closeRecruitment(project, now);
        }
        paymentLifecycle.advance(project, now);
    }

    public void extendPaymentLocked(Project project, LocalDateTime deadline, LocalDateTime now) {
        project.extendPayment(deadline);
        paymentLifecycle.resume(project, now);
    }

    public void completePaymentLocked(Project project, LocalDateTime now) {
        paymentLifecycle.completeByArtist(project, now);
    }

    public void confirmFailureLocked(Project project, LocalDateTime now) {
        if ("GOAL_NOT_REACHED".equals(project.getFailureReason())) {
            tickets.findByProjectIdAndStatus(project.getId(), ParticipationStatus.BOARDING)
                    .forEach(ticket -> ticket.close(ParticipationStatus.RECRUIT_FAILED,
                            Participation.ClosureReason.RECRUIT_FAILED, now));
        } else {
            paymentLifecycle.closeAfterFailure(project, now);
            // 결제 미달 실패 확정: 이미 결제한 금액은 전액 자동 환불한다(G1, 기능명세 7.1.1).
            refunds.openForPaymentFailure(project, now);
        }
        project.confirmFailure();
    }

    private void closeRecruitment(Project project, LocalDateTime now) {
        if (!project.hasReachedGoal()) {
            project.awaitFailureDecision("GOAL_NOT_REACHED", now);
            return;
        }
        project.openPayment(project.getFundingEndAt());
        Map<String, ProjectCountry> destinations = countries.findAllByProjectIdOrderByCountryCode(project.getId()).stream()
                .collect(Collectors.toMap(ProjectCountry::getCountryCode, Function.identity()));
        destinations.values().forEach(ProjectCountry::capturePaymentCapacity);
        for (Participation ticket : tickets.findByProjectIdAndStatus(project.getId(), ParticipationStatus.BOARDING)) {
            ticket.openPayment();
            paymentOpening.open(ticket, destinations.get(ticket.getCountryCode()), ticket.defaultPaymentDeadline());
        }
    }
}
