package com.jogakbo.domain.settlement.service;
import com.jogakbo.domain.participation.entity.*;
import com.jogakbo.domain.project.entity.*;
import com.jogakbo.domain.settlement.entity.Settlement;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.LocalDateTime;
import java.util.*;

@Service @RequiredArgsConstructor
public class SettlementCreator {
    private final EntityManager em;
    private final com.jogakbo.domain.web3.service.EscrowSettlementSync escrow;
    @Transactional(propagation=Propagation.MANDATORY)
    public void createIfAbsent(Project project){
        // All callers serialize on the same project row. The database unique key is the last guard.
        em.lock(project,LockModeType.PESSIMISTIC_WRITE);
        if(project.getStatus()!=ProjectStatus.SHIPPED)return;
        if(em.createQuery("select count(s) from Settlement s where s.projectId=:id",Long.class).setParameter("id",project.getId()).getSingleResult()>0)return;
        var rows=em.createQuery("""
                select p,t from ParticipationPayment p, Participation t where p.participationId=t.id
                and t.project.id=:id and p.status=:paid order by p.id
                """,Object[].class).setParameter("id",project.getId()).setParameter("paid",ParticipationPayment.Status.PAID).getResultList();
        if(rows.isEmpty())return;
        var eligible=new HashSet<String>();
        long cardGross=0,usdcGross=0,cardQuantity=0,usdcQuantity=0;int cardCount=0,usdcCount=0;
        Set<Integer> units=new HashSet<>();
        for(var row:rows){var p=(ParticipationPayment)row[0];var t=(Participation)row[1];eligible.add(t.getCountryCode());units.add(p.getUnitPrice());
            if(p.getPaymentMethodType()==PaymentMethodType.CARD){cardGross=Math.addExact(cardGross,p.getItemAmount());cardQuantity=Math.addExact(cardQuantity,t.getQuantity());cardCount++;}
            else{usdcGross=Math.addExact(usdcGross,p.getItemAmount());usdcQuantity=Math.addExact(usdcQuantity,t.getQuantity());usdcCount++;}}
        var countries=em.createQuery("select c from ProjectCountry c where c.projectId=:id and c.countryCode in :codes",ProjectCountry.class)
                .setParameter("id",project.getId()).setParameter("codes",eligible).getResultList();
        if(countries.size()!=eligible.size()||countries.stream().anyMatch(c->c.getShippedAt()==null))return;
        LocalDateTime shipped=countries.stream().map(ProjectCountry::getShippedAt).max(Comparator.naturalOrder()).orElseThrow();
        em.persist(new Settlement(project,new Settlement.Totals(cardCount,cardQuantity,cardGross),new Settlement.Totals(usdcCount,usdcQuantity,usdcGross),units.size()==1?units.iterator().next():null,shipped));
        escrow.refresh(project.getId());
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void repair(Long projectId){
        Project p=em.find(Project.class,projectId,LockModeType.PESSIMISTIC_WRITE);
        if(p!=null)createIfAbsent(p);
    }
}
