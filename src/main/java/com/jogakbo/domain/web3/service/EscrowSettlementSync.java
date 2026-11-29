package com.jogakbo.domain.web3.service;

import com.jogakbo.domain.participation.entity.Participation;
import com.jogakbo.domain.participation.entity.ParticipationPayment;
import com.jogakbo.domain.settlement.entity.Settlement;
import com.jogakbo.domain.web3.repository.EscrowOrderRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component @RequiredArgsConstructor
public class EscrowSettlementSync {
    private final EscrowOrderRepository orders;
    private final EntityManager em;
    /** 호출자는 프로젝트 쓰기 잠금을 보유한다. 프로젝트 생성 전 도착한 Released도 생성 후 다시 집계한다. */
    public void refresh(long projectId) {
        var settlements=em.createQuery("select s from Settlement s where s.projectId=:id",Settlement.class)
                .setParameter("id",projectId).getResultList();
        if(settlements.isEmpty()) return;
        var snapshots=orders.findByProjectId(projectId).stream().collect(Collectors.toMap(
                com.jogakbo.domain.web3.entity.EscrowOrder::getParticipationId,Function.identity()));
        if(snapshots.isEmpty()) return;
        var rows=em.createQuery("select pay,t from ParticipationPayment pay, Participation t where pay.participationId=t.id and t.project.id=:id and pay.paymentMethodType=USDC and pay.status=PAID",Object[].class)
                .setParameter("id",projectId).getResultList();
        if(rows.isEmpty()) {
            if(snapshots.values().stream().allMatch(snapshot->"REFUNDED".equals(snapshot.getState()))) {
                settlements.getFirst().recordEscrowPayout(0,0,0,BigDecimal.ZERO,"REFUNDED",null,null);
            }
            return;
        }
        long quantity=0,gross=0;BigDecimal paid=BigDecimal.ZERO;boolean all=true,unbound=false;LocalDateTime last=null;String hash=null;
        for(var row:rows) {
            var payment=(ParticipationPayment)row[0];var ticket=(Participation)row[1];
            gross=Math.addExact(gross,payment.getTotalAmount());quantity=Math.addExact(quantity,ticket.getQuantity());
            var snapshot=snapshots.get(ticket.getId());
            if(snapshot==null)unbound=true;
            if(snapshot==null || snapshot.getReleasedAt()==null) {all=false;continue;}
            paid=paid.add(new BigDecimal(snapshot.amount(),6));
            if(last==null || snapshot.getReleasedAt().isAfter(last)) {last=snapshot.getReleasedAt();hash=snapshot.getReleaseTxHash();}
        }
        settlements.getFirst().recordEscrowPayout(rows.size(),quantity,gross,paid,
                all?"COMPLETED":unbound?"INTEGRATION_PENDING":"IN_PROGRESS",all?last:null,all?hash:null);
    }
}
