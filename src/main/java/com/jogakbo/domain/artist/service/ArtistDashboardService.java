package com.jogakbo.domain.artist.service;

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
    private final EntityManager em;

    public Dashboard get(Long memberId) {
        var artist = access.artist(memberId, false);
        var now = LocalDateTime.now();
        var todos = new ArrayList<Map<String,Object>>();
        var projects = em.createQuery("select p from Project p where p.artist.id=:id order by p.id", Project.class)
                .setParameter("id", artist.getId()).getResultList();
        for (var p : projects) {
            if (p.isAcceptingWaitlist(now)) {
                var pending = reminders.pending(p.getId(), now);
                var next = reminders.nextAvailableAt(p.getId());
                long paid = em.createQuery("select count(distinct t.memberId) from Participation t, ParticipationPayment pay where t.project.id=:id and pay.participationId=t.id and pay.status=:paid", Long.class)
                        .setParameter("id", p.getId()).setParameter("paid", ParticipationPayment.Status.PAID).getSingleResult();
                long total = em.createQuery("select count(distinct t.memberId) from Participation t where t.project.id=:id and t.type=:type and t.closedAt is null", Long.class)
                        .setParameter("id", p.getId()).setParameter("type", Participation.Type.BOARDING).getSingleResult();
                var row = new LinkedHashMap<String,Object>();
                row.put("type", "PAYMENT_REMINDER"); row.put("projectId", p.getId()); row.put("title", p.getTitle());
                row.put("version", p.getVersion()); row.put("pendingCount", pending.stream().map(Participation::getMemberId).distinct().count());
                row.put("pendingQuantity", pending.stream().mapToInt(Participation::getQuantity).sum());
                row.put("paidCount", paid); row.put("totalCount", total); row.put("paymentDeadline", p.getPaymentDeadline());
                row.put("remainingSeconds", Math.max(0, Duration.between(now, p.getPaymentDeadline()).toSeconds()));
                row.put("canRemind", !pending.isEmpty() && (next == null || !now.isBefore(next)));
                row.put("nextReminderAvailableAt", next); todos.add(row);
            }
            if (p.canShip()) {
                var countries = em.createQuery("""
                        select distinct t.countryCode from Participation t, ParticipationPayment pay
                        where t.project.id=:id and t.status=:production and pay.participationId=t.id and pay.status=:paid
                          and not exists (select c.id from ProjectCountry c where c.projectId=:id and c.countryCode=t.countryCode and c.shippedAt is not null)
                        order by t.countryCode
                        """, String.class).setParameter("id", p.getId()).setParameter("production", ParticipationStatus.PRODUCTION)
                        .setParameter("paid", ParticipationPayment.Status.PAID).getResultList();
                countries.forEach(c -> todos.add(Map.of("type","SHIPMENT", "projectId",p.getId(),"title",p.getTitle(),"countryCode",c)));
            }
        }
        var proposals = em.createQuery("select g.goodsType, count(g) from GoodsProposal g where g.artist.id=:id and g.status=:sent group by g.goodsType", Object[].class)
                .setParameter("id", artist.getId()).setParameter("sent", GoodsProposal.Status.SENT).getResultList();
        long count = proposals.stream().mapToLong(r -> (Long) r[1]).sum();
        if (count > 0) todos.add(Map.of("type","PROPOSAL", "newCount",count, "goodsTypes",proposals.stream().map(r -> Map.of("goodsType",r[0], "count",r[1])).toList()));
        return new Dashboard(artist.getId(), now, todos.size(), todos, projects.size());
    }
    @io.swagger.v3.oas.annotations.media.Schema(name = "ArtistDashboard")
    public record Dashboard(Long artistId, LocalDateTime asOf, int todoCount, List<Map<String,Object>> todos, int projectCount) {}
}
