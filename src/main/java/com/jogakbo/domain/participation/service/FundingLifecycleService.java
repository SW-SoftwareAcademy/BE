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
        LocalDateTime now = currentTime.get();
        if (project.getStatus() == ProjectStatus.RECRUITING && !now.isBefore(project.getFundingEndAt())) {
            closeRecruitment(project, now);
        }
        paymentLifecycle.advance(project, now);
    }

    private void closeRecruitment(Project project, LocalDateTime now) {
        var boarded = tickets.findByProjectIdAndStatus(project.getId(), ParticipationStatus.BOARDING);
        if (!project.hasReachedGoal()) {
            project.fail("GOAL_NOT_REACHED");
            boarded.forEach(ticket -> ticket.close(ParticipationStatus.RECRUIT_FAILED,
                    Participation.ClosureReason.RECRUIT_FAILED, now));
            return;
        }
        project.openPayment(project.getFundingEndAt());
        Map<String, ProjectCountry> destinations = countries.findAllByProjectIdOrderByCountryCode(project.getId()).stream()
                .collect(Collectors.toMap(ProjectCountry::getCountryCode, Function.identity()));
        destinations.values().forEach(ProjectCountry::capturePaymentCapacity);
        for (Participation ticket : boarded) {
            ticket.openPayment();
            paymentOpening.open(ticket, destinations.get(ticket.getCountryCode()), ticket.defaultPaymentDeadline());
        }
    }
}
