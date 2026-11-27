package com.jogakbo.domain.translation.service;

import com.jogakbo.domain.translation.dto.TranslationBlock;
import com.jogakbo.domain.translation.repository.TranslationStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import java.util.*;

@Service @RequiredArgsConstructor @Slf4j
public class TranslationQuery {
    private final TranslationProperties config;
    private final TranslationStore store;
    private final TranslationSources sourceAccess;
    private final ApplicationEventPublisher events;
    public List<TranslationBlock> read(List<TranslationSource> sources,String requested) {
        String language=TranslationSource.language(requested);
        Set<String> visible;
        try { visible=sourceAccess.visible(sources); } catch(RuntimeException e) { visible=Set.of(); }
        var allowed=visible;
        var enabled=sources.stream().filter(s->allowed.contains(s.key())).filter(s->config.allows(s.type())).toList();
        Map<String,TranslationStore.Row> rows=new HashMap<>();
        try {
            for(var row:store.read(enabled,language)) rows.put(row.type()+":"+row.targetId()+":"+row.field(),row);
        } catch(RuntimeException e) { log.warn("번역 읽기 실패. code=TRANSLATION_READ_FAILED"); }
        List<TranslationBlock> blocks=new ArrayList<>(); List<TranslationSource> missing=new ArrayList<>();
        for(var source:sources) {
            if(!visible.contains(source.key())) { blocks.add(null); continue; }
            Map<String,String> fields=new TreeMap<>(); Set<String> detected=new HashSet<>();
            boolean pending=false, failed=false, needed=false;
            if(!config.allows(source.type())) { blocks.add(new TranslationBlock(language,"UNAVAILABLE",false,null,Map.of())); continue; }
            for(var field:source.fields().entrySet()) {
                String sourceLanguage=TranslationSource.detect(field.getValue());
                var row=rows.get(source.key()+":"+field.getKey());
                boolean fresh=row!=null && row.hash().equals(TranslationSource.hash(field.getValue()));
                if(fresh && row.sourceLanguage()!=null) sourceLanguage=row.sourceLanguage();
                if(sourceLanguage!=null) detected.add(sourceLanguage); else detected.add("unknown");
                if(language.equals(sourceLanguage)) continue;
                needed=true;
                if(fresh && "DONE".equals(row.status())) fields.put(field.getKey(),row.text());
                else if(fresh && "FAILED".equals(row.status())) { failed=true; }
                else { pending=true; missing.add(source); }
            }
            String status=!fields.isEmpty()?"DONE":pending?"PENDING":failed?"UNAVAILABLE":!needed?"NOT_NEEDED":"UNAVAILABLE";
            String original=detected.size()==1 && !detected.contains("unknown")?detected.iterator().next():null;
            blocks.add(new TranslationBlock(language,status,!fields.isEmpty(),original,fields));
        }
        if(!missing.isEmpty()) try { events.publishEvent(new TranslationQueue.Missing(List.copyOf(missing))); }
        catch(RuntimeException e) { log.warn("번역 보충 접수 실패. code=QUEUE_REJECTED"); }
        return blocks;
    }
}
