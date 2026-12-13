package com.jogakbo.domain.artist.service;

import com.jogakbo.domain.artist.dto.response.ArtistTodo;
import com.jogakbo.domain.project.service.*;
import com.jogakbo.domain.project.entity.*;
import com.jogakbo.domain.participation.entity.*;
import com.jogakbo.domain.proposal.entity.GoodsProposal;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArtistDashboardService {
    private final ProjectStudioAccess access;
    private final PaymentReminderService reminders;
    private final com.jogakbo.domain.participation.repository.ParticipationRepository tickets;
    private final EntityManager em;

    public Dashboard get(Long memberId) {
        var artist = access.artist(memberId, false);
        var now = LocalDateTime.now();
        var todos = new ArrayList<ArtistTodo>();
        var projects = em.createQuery("select p from Project p where p.artist.id=:id order by p.id", Project.class)
                .setParameter("id", artist.getId()).getResultList();
        for (var p : projects) {
            if (p.isAcceptingWaitlist(now)) {
                var pending = reminders.pending(p.getId(), now);
                var pendingTickets = tickets.findStudioPendingTickets(p.getId());
                var next = reminders.nextAvailableAt(p.getId());
                long paid = em.createQuery("select count(distinct t.memberId) from Participation t, ParticipationPayment pay where t.project.id=:id and pay.participationId=t.id and pay.status=:paid", Long.class)
                        .setParameter("id", p.getId()).setParameter("paid", ParticipationPayment.Status.PAID).getSingleResult();
                long total = em.createQuery("select count(distinct t.memberId) from Participation t where t.project.id=:id and t.type=:type and t.closedAt is null", Long.class)
                        .setParameter("id", p.getId()).setParameter("type", Participation.Type.BOARDING).getSingleResult();
                todos.add(new ArtistTodo.PaymentReminder("PAYMENT_REMINDER", p.getId(), p.getTitle(), p.getVersion(),
                        pendingTickets.size(),
                        pendingTickets.stream().mapToInt(Participation::getQuantity).sum(), paid, total, p.getPaymentDeadline(),
                        Math.max(0, Duration.between(now, p.getPaymentDeadline()).toSeconds()),
                        !pending.isEmpty() && (next == null || !now.isBefore(next)), next));
            }
            if (p.canShip()) {
                var countries = em.createQuery("""
                        select distinct t.countryCode from Participation t, ParticipationPayment pay
                        where t.project.id=:id and t.status=:production and pay.participationId=t.id and pay.status=:paid
                          and not exists (select c.id from ProjectCountry c where c.projectId=:id and c.countryCode=t.countryCode and c.shippedAt is not null)
                        order by t.countryCode
                        """, String.class).setParameter("id", p.getId()).setParameter("production", ParticipationStatus.PRODUCTION)
                        .setParameter("paid", ParticipationPayment.Status.PAID).getResultList();
                countries.forEach(c -> todos.add(new ArtistTodo.Shipment("SHIPMENT", p.getId(), p.getTitle(), c)));
            }
        }
        var proposals = em.createQuery("select g.goodsType, count(g) from GoodsProposal g where g.artist.id=:id and g.status=:sent group by g.goodsType", Object[].class)
                .setParameter("id", artist.getId()).setParameter("sent", GoodsProposal.Status.SENT).getResultList();
        long count = proposals.stream().mapToLong(r -> (Long) r[1]).sum();
        if (count > 0) todos.add(new ArtistTodo.Proposal("PROPOSAL", count, proposals.stream()
                .map(r -> new ArtistTodo.GoodsTypeCount(String.valueOf(r[0]), (Long) r[1])).toList()));
        return new Dashboard(artist.getId(), now, todos.size(), todos, projects.size());
    }
    @io.swagger.v3.oas.annotations.media.Schema(name = "ArtistDashboard")
    public record Dashboard(Long artistId, LocalDateTime asOf, int todoCount, List<ArtistTodo> todos, int projectCount) {}
}
