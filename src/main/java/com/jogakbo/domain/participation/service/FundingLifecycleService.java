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
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FundingLifecycleService {
    private final ProjectRepository projects;
    private final ProjectCountryRepository countries;
    private final ParticipationRepository tickets;
    private final TicketPaymentOpening paymentOpening;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void advance(long projectId, LocalDateTime now) {
        Project project = projects.findLockedByIdAndStatusIn(projectId, Set.of(ProjectStatus.RECRUITING))
                .orElse(null);
        if (project == null || now.isBefore(project.getFundingEndAt())) {
            return;
        }
        var boarded = tickets.findByProjectIdAndStatus(projectId, ParticipationStatus.BOARDING);
        if (!project.hasReachedGoal()) {
            project.fail("GOAL_NOT_REACHED");
            boarded.forEach(ticket -> ticket.close(ParticipationStatus.RECRUIT_FAILED,
                    Participation.ClosureReason.RECRUIT_FAILED, now));
            return;
        }
        project.openPayment(project.getFundingEndAt());
        Map<String, ProjectCountry> destinations = countries.findAllByProjectIdOrderByCountryCode(projectId).stream()
                .collect(Collectors.toMap(ProjectCountry::getCountryCode, Function.identity()));
        for (Participation ticket : boarded) {
            ticket.openPayment();
            paymentOpening.open(ticket, destinations.get(ticket.getCountryCode()), ticket.defaultPaymentDeadline());
        }
    }
}
