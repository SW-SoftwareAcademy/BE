package com.jogakbo.domain.translation.service;

import com.jogakbo.domain.translation.ai.*;
import com.jogakbo.domain.translation.repository.TranslationStore;
import com.jogakbo.domain.translation.repository.TranslationStore.Row;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;

@Component @Slf4j
public class TranslationWorker {
    private final TranslationProperties config;
    private final TranslationSources sources;
    private final TranslationStore store;
    private final TranslationEngine engine;
    private final TranslationOutput output;
    private final TransactionTemplate transaction;
    public TranslationWorker(TranslationProperties config,TranslationSources sources,TranslationStore store,
            TranslationEngine engine,TranslationOutput output,PlatformTransactionManager manager) {
        this.config=config; this.sources=sources; this.store=store; this.engine=engine; this.output=output;
        transaction=new TransactionTemplate(manager); transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }
    record Claim(String type,long id,String language,String token,List<Row> rows,Map<String,String> fields) {}
    @Scheduled(initialDelayString="${translation.delay-ms:60000}",fixedDelayString="${translation.delay-ms:60000}")
    public void tick() {
        if(!config.isEnabled()) return;
        try {
            transaction.executeWithoutResult(tx->store.expireExhausted(config));
            var candidates=store.candidates(config); var seen=new HashSet<String>();
            for(var row:candidates) if(config.allows(row.type()) && seen.add(row.type()+":"+row.targetId()+":"+row.language()))
                process(row.type(),row.targetId(),row.language());
        } catch(RuntimeException e) { log.warn("번역 작업 조회 실패. code=WORKER_FAILED"); }
    }
    public void process(String type,long id,String language) {
        if(!config.allows(type)) return;
        Claim claim;
        try { claim=transaction.execute(tx->claim(type,id,language)); }
        catch(RuntimeException e) { log.warn("번역 선점 실패. code=CLAIM_FAILED"); return; }
        if(claim==null) return;
        Map<String,TranslationOutput.Checked> results;
        try { results=output.validate(language,claim.fields(),engine.translate(language,claim.fields())); }
        catch(RuntimeException e) {
            results=new TreeMap<>(); for(String field:claim.fields().keySet()) results.put(field,new TranslationOutput.Checked(null,null,"ENGINE_FAILED"));
        }
        var completed=results;
        try { transaction.executeWithoutResult(tx->{
            var current=sources.load(type,id,true); // locked source recheck immediately before result write
            for(var row:claim.rows()) {
                String text=current==null?null:current.fields().get(row.field());
                if(text==null) { store.finish(row,claim.token(),"FAILED",null,null,"SOURCE_MISSING",engine.model()); continue; }
                if(!TranslationSource.hash(text).equals(row.hash())) { store.enqueue(current,config); continue; }
                var result=completed.get(row.field());
                boolean skipped=language.equals(result.sourceLanguage());
                store.finish(row,claim.token(),result.failure()!=null?"FAILED":skipped?"SKIPPED":"DONE",
                        result.failure()!=null || skipped?null:result.text(),result.sourceLanguage(),result.failure(),engine.model());
            }
        }); } catch(RuntimeException e) { log.warn("번역 저장 실패. code=RESULT_SAVE_FAILED"); }
    }
    private Claim claim(String type,long id,String language) {
        var source=sources.load(type,id,true);
        if(source==null) {
            for(var row:store.groupAll(type,id)) store.retire(row,config.getMaxAttempts());
            return null;
        }
        store.enqueue(source,config);
        var rows=store.group(type,id,language,true);
        var now=TranslationStore.now();
        // One active lease per target/language, including fields added while a previous call is running.
        if(rows.stream().anyMatch(r->"CLAIMED".equals(r.failure()) && r.updated().isAfter(now.minusSeconds(
                Math.max(config.getLeaseSeconds(),config.getTimeoutSeconds()+30))))) return null;
        var eligible=rows.stream().filter(r->r.attempts()<config.getMaxAttempts()
                && ("PENDING".equals(r.status()) || "FAILED".equals(r.status()) && !r.updated().isAfter(now.minusSeconds(config.getRetrySeconds()))))
                .filter(r->source.fields().containsKey(r.field()) && r.hash().equals(TranslationSource.hash(source.fields().get(r.field())))).toList();
        if(eligible.isEmpty() || !store.reserveCall(config.getDailyCalls())) return null;
        String token=UUID.randomUUID().toString(); Map<String,String> fields=new TreeMap<>();
        for(var row:eligible) { store.claim(row,token); fields.put(row.field(),source.fields().get(row.field())); }
        return new Claim(type,id,language,token,eligible,fields);
    }
}
