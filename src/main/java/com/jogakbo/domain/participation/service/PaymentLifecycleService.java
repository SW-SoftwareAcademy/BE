package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.entity.ProjectCountry;
import com.jogakbo.domain.project.entity.ProjectStatus;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
class PaymentLifecycleService {
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;
    private final ProjectCountryRepository countries;
    private final TicketPaymentOpening paymentOpening;

    // All callers hold the project write lock for this entire operation.
    void advance(Project project, LocalDateTime now) {
        if (project.getStatus() != ProjectStatus.PAYMENT || project.getPaymentCompletedAt() != null) {
            return;
        }
        List<ProjectCountry> destinations = captureCapacities(project);
        Map<String, ProjectCountry> byCountry = destinations.stream()
                .collect(Collectors.toMap(ProjectCountry::getCountryCode, Function.identity()));
        var pending = tickets.findByProjectIdAndStatus(project.getId(), ParticipationStatus.PAYMENT_PENDING);
        Map<Long, ParticipationPayment> records = pending.isEmpty() ? Map.of()
                : payments.findByParticipationIdIn(pending.stream().map(Participation::getId).toList()).stream()
                .collect(Collectors.toMap(ParticipationPayment::getParticipationId, Function.identity()));
        for (Participation ticket : pending) {
            ParticipationPayment payment = records.get(ticket.getId());
            if (payment == null) {
                throw new IllegalStateException("결제 대기 뱃표에 결제 정보가 없습니다. participationId=" + ticket.getId());
            }
            if (payment.getStatus() == ParticipationPayment.Status.PAID) {
                ticket.acknowledgePayment();
            } else if (!payment.hasBeenPaid() && (!now.isBefore(payment.getPaymentDeadline())
                    || !now.isBefore(project.getPaymentDeadline()))) {
                payment.expire(now);
                ticket.close(ParticipationStatus.EXPIRED, Participation.ClosureReason.PAYMENT_EXPIRED, now);
                project.adjustBoardedQuantity(-ticket.getQuantity());
                byCountry.get(ticket.getCountryCode()).adjustBoarding(-ticket.getQuantity(), -1);
            }
        }

        var paid = payments.findPaidTotal(project.getId());
        if (!now.isBefore(project.getPaymentDeadline())) {
            if (paid.getPaidAmount() < project.getGoalAmount()) {
                project.fail("PAYMENT_INCOMPLETE");
                tickets.findByProjectIdAndStatusIn(project.getId(),
                        Set.of(ParticipationStatus.PAYMENT_PENDING, ParticipationStatus.DEPARTURE_PENDING)).forEach(ticket ->
                        ticket.close(ParticipationStatus.RECRUIT_FAILED, Participation.ClosureReason.RECRUIT_FAILED, now));
            } else {
                project.completePayment(now);
            }
            endWaiting(project, now);
            return;
        }
        if (paid.getPaidQuantity() >= project.getPaymentCapacityQuantity()
                && paid.getPaidAmount() >= project.getGoalAmount()) {
            project.completePayment(now);
            endWaiting(project, now);
            return;
        }
        promote(project, destinations, now);
    }

    List<ProjectCountry> captureCapacities(Project project) {
        project.capturePaymentCapacity();
        var destinations = countries.findAllByProjectIdOrderByCountryCode(project.getId());
        destinations.forEach(ProjectCountry::capturePaymentCapacity);
        return destinations;
    }

    private void promote(Project project, List<ProjectCountry> destinations, LocalDateTime now) {
        Map<Participation, ProjectCountry> promoted = new LinkedHashMap<>();
        for (ProjectCountry country : destinations) {
            while (country.getQuantity() < country.getPaymentCapacityQuantity()) {
                var first = tickets.findFirstByProjectIdAndCountryCodeAndStatusOrderByWaitingNumberAsc(
                        project.getId(), country.getCountryCode(), ParticipationStatus.WAITING);
                int available = country.getPaymentCapacityQuantity() - country.getQuantity();
                if (first.isEmpty() || first.get().getQuantity() > available) {
                    break;
                }
                Participation next = first.get();
                next.promote(tickets.lastBoardingNumber(project.getId()) + 1, now);
                project.adjustBoardedQuantity(next.getQuantity());
                country.adjustBoarding(next.getQuantity(), 1);
                promoted.put(next, country);
            }
        }
        promoted.forEach((ticket, country) -> paymentOpening.open(ticket, country, ticket.defaultPaymentDeadline()));
    }

    private void endWaiting(Project project, LocalDateTime now) {
        tickets.findByProjectIdAndStatus(project.getId(), ParticipationStatus.WAITING).forEach(ticket ->
                ticket.close(ParticipationStatus.WAITING_ENDED, Participation.ClosureReason.WAITING_ENDED, now));
    }
}
