package com.jogakbo.domain.participation.service;

import com.jogakbo.domain.member.service.MemberAccess;
import com.jogakbo.domain.participation.dto.request.TicketListRequest;
import com.jogakbo.domain.participation.dto.response.TicketList;
import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.project.entity.Project;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import com.jogakbo.global.common.PageInfo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.jogakbo.domain.participation.entity.ParticipationStatus.PAYMENT_PENDING;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TicketQueryService {
    private final MemberAccess members;
    private final ParticipationRepository tickets;
    private final ParticipationPaymentRepository payments;
    private final ProjectCountryRepository countries;

    public TicketList list(Long memberId, TicketListRequest request) {
        members.findFan(memberId);
        var page = tickets.findByMemberIdAndStatusInOrderByIdDesc(memberId, request.statuses(), request.page());
        List<Participation> pending = request.active() ? tickets.findByMemberIdAndStatus(memberId, PAYMENT_PENDING)
                : List.of();
        Map<Long, ParticipationPayment> paymentRecords = paymentRecords(page.getContent(), pending);
        Map<Long, Progress> progressByProject = new HashMap<>();
        var items = page.getContent().stream()
                .map(ticket -> listItem(ticket, paymentRecords.get(ticket.getId()), progressByProject)).toList();
        return new TicketList(counts(memberId, request), pendingPayment(pending, paymentRecords), items, PageInfo.from(page));
    }

    private Map<String, Long> counts(Long memberId, TicketListRequest request) {
        var grouped = new EnumMap<ParticipationStatus, Long>(ParticipationStatus.class);
        tickets.findStatusCounts(memberId, request.tabStatuses())
                .forEach(entry -> grouped.put(entry.getStatus(), entry.getTotal()));
        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("total", grouped.values().stream().mapToLong(Long::longValue).sum());
        if (request.active()) {
            Arrays.stream(ParticipationStatus.values()).filter(ParticipationStatus.ACTIVE::contains)
                    .forEach(state -> counts.put(state.name(), grouped.getOrDefault(state, 0L)));
        } else {
            counts.put("RECEIVED", grouped.getOrDefault(ParticipationStatus.RECEIVED, 0L));
            counts.put("CANCELLED_OR_FAILED", ParticipationStatus.CANCELLED_OR_FAILED.stream()
                    .mapToLong(state -> grouped.getOrDefault(state, 0L)).sum());
        }
        return counts;
    }

    private Map<Long, ParticipationPayment> paymentRecords(List<Participation> page, List<Participation> pending) {
        List<Long> ids = Stream.concat(page.stream(), pending.stream()).map(Participation::getId).distinct().toList();
        return ids.isEmpty() ? Map.of() : payments.findByParticipationIdIn(ids).stream()
                .collect(Collectors.toMap(ParticipationPayment::getParticipationId, Function.identity()));
    }

    private static TicketList.PendingPayment pendingPayment(List<Participation> pending, Map<Long, ParticipationPayment> records) {
        var candidates = pending.stream().map(ticket -> new PaymentDeadline(ticket.getId(),
                        deadline(ticket, records.get(ticket.getId()))))
                .filter(candidate -> candidate.at() != null).toList();
        return candidates.stream().min(Comparator.comparing(PaymentDeadline::at).thenComparing(PaymentDeadline::id))
                .map(first -> new TicketList.PendingPayment(candidates.size(), first.at(), first.id())).orElse(null);
    }

    private TicketList.Item listItem(Participation ticket, ParticipationPayment payment, Map<Long, Progress> progressByProject) {
        Project project = ticket.getProject();
        ParticipationStatus status = ticket.getStatus();
        boolean boarding = status == ParticipationStatus.BOARDING;
        var summary = new TicketList.ProjectSummary(project.getId(), project.getTitle(), thumbnail(project),
                project.getArtist().getArtistName());
        var progress = status == ParticipationStatus.DEPARTURE_PENDING
                ? progressByProject.computeIfAbsent(project.getId(), ignored -> progress(project)) : null;
        return new TicketList.Item(ticket.getId(), status, ticket.visibleBoardingNumber(), ticket.visibleWaitingNumber(),
                summary, ticket.getCountryCode(), ticket.getQuantity(),
                status == PAYMENT_PENDING && payment != null ? payment.getTotalAmount() : null,
                status == PAYMENT_PENDING ? deadline(ticket, payment) : null,
                boarding ? project.getCurrentQuantity() : null, boarding ? project.getGoalQuantity() : null,
                boarding ? project.getFundingEndAt() : null, progress == null ? null : progress.paid(),
                progress == null ? null : progress.total(), null,
                ticket.getReceivedAt() == null ? ticket.getClosedAt() : ticket.getReceivedAt(), refund(payment));
    }

    private Progress progress(Project project) {
        return new Progress(paidCount(project), countries.findParticipantTotals(List.of(project.getId()))
                .stream().mapToLong(ProjectCountryRepository.ParticipantTotal::getParticipantCount).sum());
    }

    private long paidCount(Project project) {
        return payments.countInProject(project.getId(), ParticipationPayment.Status.PAID);
    }

    private static LocalDateTime deadline(Participation ticket, ParticipationPayment payment) {
        if (payment != null) {
            return payment.getPaymentDeadline();
        }
        return ticket.defaultPaymentDeadline();
    }

    private static Integer refund(ParticipationPayment payment) {
        return payment == null ? null : payment.getRefundedAmount();
    }

    private static String thumbnail(Project project) {
        return project.getImageUrls().isEmpty() ? null : project.getImageUrls().getFirst();
    }

    private record Progress(long paid, long total) {}
    private record PaymentDeadline(Long id, LocalDateTime at) {}
}
