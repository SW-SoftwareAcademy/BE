package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.dto.response.TicketCancellation;
import com.jogakbo.domain.participation.dto.response.TicketReceipt;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.exception.ParticipationErrorCode;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.domain.project.repository.ProjectRepository;
import com.jogakbo.global.exception.CustomException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class TicketLifecycleService {
    private static final Set<ParticipationStatus> CANCELLABLE =
            Set.of(ParticipationStatus.BOARDING, ParticipationStatus.WAITING, ParticipationStatus.PAYMENT_PENDING);

    private final MemberAccess members;
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;
    private final ProjectRepository projects;
    private final ProjectCountryRepository countries;
    private final TicketPaymentOpening paymentOpening;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TicketCancellation cancel(Long memberId, long id) {
        Participation ticket = lockProjectAndLoadTicket(memberId, id);
        if (ticket.getStatus() == ParticipationStatus.CANCELLED) {
            return cancellation(ticket);
        }
        Project project = ticket.getProject();
        var payment = payments.findByParticipationId(id);
        if (payment.filter(ParticipationPayment::hasBeenPaid).isPresent()) {
            throw new CustomException(ParticipationErrorCode.ALREADY_PAID);
        }
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        if ((project.getStatus() == ProjectStatus.RECRUITING && !now.isBefore(project.getFundingEndAt()))
                || (project.getStatus() == ProjectStatus.PAYMENT && !project.isAcceptingWaitlist(now))
                || !CANCELLABLE.contains(ticket.getStatus())
                || (project.getStatus() != ProjectStatus.RECRUITING && project.getStatus() != ProjectStatus.PAYMENT)
                || payment.filter(record -> record.getStatus() == ParticipationPayment.Status.ACTION_REQUIRED).isPresent()) {
            throw new CustomException(ParticipationErrorCode.CANCELLATION_UNAVAILABLE);
        }

        ticket.cancel(now);
        if (ticket.getType() == Participation.Type.BOARDING) {
            if (project.getStatus() == ProjectStatus.PAYMENT) {
                project.capturePaymentCapacity();
            }
            project.adjustBoardedQuantity(-ticket.getQuantity());
            country(ticket).adjustBoarding(-ticket.getQuantity(), -1);
        }
        if (project.isAcceptingWaitlist(now)) {
            project.capturePaymentCapacity();
            promoteWaitingTickets(project, now);
        }
        return cancellation(ticket);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TicketReceipt receive(Long memberId, long id) {
        Participation ticket = lockProjectAndLoadTicket(memberId, id);
        if (ticket.getStatus() == ParticipationStatus.SHIPPED) {
            ticket.receive(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        } else if (ticket.getStatus() != ParticipationStatus.RECEIVED) {
            throw new CustomException(ParticipationErrorCode.RECEIPT_UNAVAILABLE);
        }
        return new TicketReceipt(ticket.getId(), ticket.getStatus(), ticket.getReceivedAt());
    }

    private Participation lockProjectAndLoadTicket(Long memberId, long id) {
        members.lockFan(memberId);
        // All ticket writes take the same project lock before loading mutable ticket state.
        Long projectId = tickets.findOwnedProjectId(id, memberId)
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.NOT_FOUND));
        projects.findLockedByIdAndStatusIn(projectId, EnumSet.allOf(ProjectStatus.class))
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.NOT_FOUND));
        return tickets.findByIdAndMemberId(id, memberId)
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.NOT_FOUND));
    }

    private void promoteWaitingTickets(Project project, LocalDateTime now) {
        Map<Participation, ProjectCountry> promoted = new LinkedHashMap<>();
        while (project.getCurrentQuantity() < project.getPaymentCapacityQuantity()) {
            var first = tickets.findFirstByProjectIdAndStatusOrderByWaitingNumberAsc(
                    project.getId(), ParticipationStatus.WAITING);
            int available = project.getPaymentCapacityQuantity() - project.getCurrentQuantity();
            if (first.isEmpty() || first.get().getQuantity() > available) {
                break;
            }
            Participation next = first.get();
            next.promote(tickets.lastBoardingNumber(project.getId()) + 1, now);
            project.adjustBoardedQuantity(next.getQuantity());
            ProjectCountry destination = country(next);
            destination.adjustBoarding(next.getQuantity(), 1);
            promoted.put(next, destination);
        }
        promoted.forEach((ticket, destination) -> paymentOpening.open(ticket, destination, ticket.defaultPaymentDeadline()));
    }

    private ProjectCountry country(Participation ticket) {
        return countries.findByProjectIdAndCountryCode(ticket.getProject().getId(), ticket.getCountryCode())
                .orElseThrow(() -> new CustomException(ParticipationErrorCode.COUNTRY_UNAVAILABLE));
    }

    private static TicketCancellation cancellation(Participation ticket) {
        return new TicketCancellation(ticket.getId(), ticket.getStatus(), ticket.getClosedAt());
    }
}
