package com.jogakbo.domain.translation.repository;

import com.jogakbo.domain.translation.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import java.time.*;
import java.util.*;

@Repository @RequiredArgsConstructor
public class TranslationStore {
    private final JdbcTemplate jdbc;
    public record Row(long id,String type,long targetId,String field,String language,String hash,String sourceLanguage,
                      String text,String status,String failure,int attempts,String engine,LocalDateTime updated) {}
    public static LocalDateTime now() {
        // DATETIME(6) stores microseconds. Truncate before binding so DB rounding cannot create a future retry time.
        return LocalDateTime.now(ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }
    public List<Row> read(Collection<TranslationSource> sources,String language) {
        if(sources.isEmpty()) return List.of();
        var params=new HashMap<String,Object>(); params.put("language",language);
        var predicates=new ArrayList<String>(); int index=0;
        var groups=new TreeMap<String,List<Long>>();
        for(var source:sources) groups.computeIfAbsent(source.type(),ignored->new ArrayList<>()).add(source.id());
        for(var group:groups.entrySet()) {
            predicates.add("(target_type=:type"+index+" AND target_id IN (:ids"+index+"))");
            params.put("type"+index,group.getKey()); params.put("ids"+index,group.getValue()); index++;
        }
        return new NamedParameterJdbcTemplate(jdbc).query("SELECT * FROM content_translations WHERE language_code=:language AND ("
                +String.join(" OR ",predicates)+")",params,(rs,n)->row(rs));
    }
    public List<Row> group(String type,long id,String lang,boolean lock) {
        return jdbc.query("SELECT * FROM content_translations WHERE target_type=? AND target_id=? AND language_code=? ORDER BY id"
                +(lock?" FOR UPDATE":""),(rs,n)->row(rs),type,id,lang);
    }
    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Row(rs.getLong("id"),rs.getString("target_type"),rs.getLong("target_id"),rs.getString("field_name"),
                rs.getString("language_code"),rs.getString("source_hash"),rs.getString("source_language"),rs.getString("translated_text"),
                rs.getString("status"),rs.getString("failure_code"),rs.getInt("attempt_count"),rs.getString("engine"),
                rs.getObject("updated_at",LocalDateTime.class));
    }
    public void enqueue(TranslationSource source,TranslationProperties config) {
        // Removed/null source fields must not leave old pending rows at the head of the queue.
        var obsolete=groupAll(source.type(),source.id()).stream().filter(r->!source.fields().containsKey(r.field())).toList();
        for(var row:obsolete) retire(row,config.getMaxAttempts());
        for(String language:List.of("ko","en","ja")) for(var field:source.fields().entrySet()) {
            String hash=TranslationSource.hash(field.getValue()), detected=TranslationSource.detect(field.getValue());
            String failure=field.getValue().length()>config.limit(source.type(),field.getKey())?"SOURCE_TOO_LONG":null;
            String status=failure!=null?"FAILED":language.equals(detected)?"SKIPPED":"PENDING";
            int attempts=failure!=null?config.getMaxAttempts():0;
            String update="UPDATE content_translations SET source_hash=?,source_language=?,translated_text=NULL,status=?,failure_code=?,"
                    +"attempt_count=?,engine=NULL,updated_at=? WHERE target_type=? AND target_id=? AND field_name=? AND language_code=? AND source_hash<>?";
            Object[] args={hash,detected,status,failure,attempts,now(),source.type(),source.id(),field.getKey(),language,hash};
            jdbc.update(update,args);
            try {
                jdbc.update("INSERT INTO content_translations (target_type,target_id,field_name,language_code,source_hash,source_language,"
                        +"status,failure_code,attempt_count,created_at,updated_at) SELECT ?,?,?,?,?,?,?,?,?,?,? WHERE NOT EXISTS "
                        +"(SELECT 1 FROM content_translations WHERE target_type=? AND target_id=? AND field_name=? AND language_code=?)",
                        source.type(),source.id(),field.getKey(),language,hash,detected,status,failure,attempts,now(),now(),
                        source.type(),source.id(),field.getKey(),language);
            } catch(DuplicateKeyException ignored) { jdbc.update(update,args); }
        }
    }
    public List<Row> candidates(TranslationProperties config) {
        return jdbc.query("SELECT * FROM content_translations WHERE attempt_count<? AND "
                +allowedTypes(config)+" AND "
                +"((status='PENDING' AND (failure_code IS NULL OR updated_at<?)) OR (status='FAILED' AND updated_at<?)) "
                +"ORDER BY updated_at,id LIMIT ?",(rs,n)->row(rs),config.getMaxAttempts(),
                now().minusSeconds(Math.max(config.getLeaseSeconds(),config.getTimeoutSeconds()+30)),
                now().minusSeconds(config.getRetrySeconds()),Math.max(1,config.getBatchSize()));
    }
    private String allowedTypes(TranslationProperties config) {
        var enabled=TranslationSources.FIELDS.keySet().stream().filter(config::allows).sorted().map(t->"'"+t+"'").toList();
        return enabled.isEmpty()?"1=0":"target_type IN ("+String.join(",",enabled)+")";
    }
    public List<Row> groupAll(String type,long id) {
        return jdbc.query("SELECT * FROM content_translations WHERE target_type=? AND target_id=? ORDER BY id",
                (rs,n)->row(rs),type,id);
    }
    public void retire(Row row,int maxAttempts) {
        jdbc.update("UPDATE content_translations SET status='FAILED',translated_text=NULL,failure_code='SOURCE_MISSING',attempt_count=?,engine=NULL,updated_at=? WHERE id=?",
                maxAttempts,now(),row.id());
    }
    public boolean reserveCall(int limit) {
        var date=now().toLocalDate();
        try { jdbc.update("INSERT INTO translation_daily_usage (usage_date,call_count) SELECT ?,0 WHERE NOT EXISTS "
                +"(SELECT 1 FROM translation_daily_usage WHERE usage_date=?)",date,date); }
        catch(DuplicateKeyException ignored) { }
        return jdbc.update("UPDATE translation_daily_usage SET call_count=call_count+1 WHERE usage_date=? AND call_count<?",date,Math.max(0,limit))==1;
    }
    public void claim(Row row,String token) {
        jdbc.update("UPDATE content_translations SET status='PENDING',failure_code='CLAIMED',engine=?,attempt_count=attempt_count+1,updated_at=? WHERE id=?",
                token,now(),row.id());
    }
    public void finish(Row row,String token,String status,String text,String detected,String failure,String model) {
        jdbc.update("UPDATE content_translations SET status=?,translated_text=?,source_language=?,failure_code=?,engine=?,updated_at=? "
                +"WHERE id=? AND engine=? AND failure_code='CLAIMED' AND source_hash=?",status,text,detected,failure,
                model==null?null:model.substring(0,Math.min(40,model.length())),now(),row.id(),token,row.hash());
    }
    public void expireExhausted(TranslationProperties config) {
        jdbc.update("UPDATE content_translations SET status='FAILED',failure_code='LEASE_EXPIRED',engine=NULL,updated_at=? "
                +"WHERE failure_code='CLAIMED' AND attempt_count>=? AND updated_at<?",now(),config.getMaxAttempts(),
                now().minusSeconds(Math.max(config.getLeaseSeconds(),config.getTimeoutSeconds()+30)));
    }
}
