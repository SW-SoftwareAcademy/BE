package com.jogakbo.domain.translation.service;

import com.jogakbo.domain.translation.repository.TranslationStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.*;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;

@Component @Slf4j
public class TranslationQueue {
    public record Changed(String type,long id) {}
    public record Missing(List<TranslationSource> sources) {}
    private final TranslationProperties config;
    private final TranslationSources sources;
    private final TranslationStore store;
    private final TaskExecutor executor;
    private final TransactionTemplate transaction;
    public TranslationQueue(TranslationProperties config,TranslationSources sources,TranslationStore store,
            @Qualifier("translationExecutor") TaskExecutor executor,PlatformTransactionManager manager) {
        this.config=config; this.sources=sources; this.store=store; this.executor=executor;
        transaction=new TransactionTemplate(manager); transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }
    @TransactionalEventListener
    public void changed(Changed event) { submit(event.type(),event.id()); }
    @EventListener
    public void missing(Missing event) {
        event.sources().stream().collect(java.util.stream.Collectors.toMap(TranslationSource::key,s->s,(a,b)->a)).values()
                .forEach(s->submit(s.type(),s.id()));
    }
    private void submit(String type,long id) {
        if(!config.allows(type)) return;
        try { executor.execute(()->enqueue(type,id)); }
        catch(RuntimeException e) { log.warn("번역 접수 실패. code=QUEUE_REJECTED type={}",type); }
    }
    public void enqueue(String type,long id) {
        if(!config.allows(type)) return;
        try { transaction.executeWithoutResult(tx->{
            // Source lock serializes first upserts and prevents an old event from replacing a newer hash.
            var source=sources.load(type,id,true); if(source!=null) store.enqueue(source,config);
        }); } catch(RuntimeException e) { log.warn("번역 큐 저장 실패. code=QUEUE_FAILED type={}",type); }
    }
}
