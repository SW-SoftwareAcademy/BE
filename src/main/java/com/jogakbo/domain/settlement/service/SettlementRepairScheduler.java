package com.jogakbo.domain.settlement.service;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.List;
@Component @RequiredArgsConstructor @Slf4j
@ConditionalOnProperty(name="app.settlement.repair-enabled",havingValue="true",matchIfMissing=true)
public class SettlementRepairScheduler {
    private final EntityManager em;
    private final SettlementCreator creator;
    @Scheduled(initialDelay=30000,fixedDelay=600000)
    public void repair(){
        // Keyset batches allow legacy rows without shipment evidence to be skipped without starving later rows.
        long after=0;
        while(true){
            List<Long> ids=em.createQuery("select p.id from Project p where p.id>:after and p.status=com.jogakbo.domain.project.entity.ProjectStatus.SHIPPED and not exists(select s.id from Settlement s where s.projectId=p.id) order by p.id",Long.class)
                    .setParameter("after",after).setMaxResults(100).getResultList();
            if(ids.isEmpty())return;
            for(Long id:ids){try{creator.repair(id);}catch(RuntimeException failure){log.warn("정산 보정 실패: projectId={}",id);}}
            after=ids.getLast();
        }
    }
}
