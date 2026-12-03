package com.jogakbo.domain.translation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.*;

/** Column names are a closed allowlist. No user-controlled SQL identifiers. */
@Component @RequiredArgsConstructor @Slf4j
public class TranslationSources {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private static final Map<String,String> TABLES=Map.of("PROJECT","projects","SURVEY","surveys",
            "ARTIST","artists","POST","posts","REVIEW","reviews","INQUIRY","project_inquiries",
            "PROPOSAL","goods_proposals");
    public static final Map<String,List<String>> FIELDS=Map.of(
            "PROJECT",List.of("title","goodsSummary","kStory","goodsSize","goodsMaterial","goodsComposition"),
            "SURVEY",List.of("title","description","artistMessage","specDescription","shipNote"),
            "ARTIST",List.of("introduction","worldview"),"POST",List.of("content"),
            "REVIEW",List.of("content"),"INQUIRY",List.of("content","answerContent"),"PROPOSAL",List.of("message","referenceText"));
    public TranslationSource load(String type,long id) { return load(type,id,false); }
    public TranslationSource load(String type,long id,boolean lock) {
        if (!TABLES.containsKey(type)) return null;
        String columns=String.join(",",FIELDS.get(type).stream().map(TranslationSources::column).toList());
        // Character descriptions live inside one JSON column, so their field names carry the list position.
        if("ARTIST".equals(type)) columns+=",characters";
        var rows=jdbc.query("SELECT " + columns + " FROM " + TABLES.get(type) + " WHERE id=?" + (lock?" FOR UPDATE":""),
                (rs,n)-> {
                    Map<String,String> values=new TreeMap<>();
                    for(String field:FIELDS.get(type)) {
                        String value=rs.getString(column(field));
                        if(value!=null && !value.isBlank()) values.put(field,value);
                    }
                    if("ARTIST".equals(type)) addCharacters(rs.getString("characters"),values);
                    return new TranslationSource(type,id,values);
                },id);
        return rows.isEmpty()?null:rows.getFirst();
    }

    private void addCharacters(String raw,Map<String,String> values) {
        if(raw==null || raw.isBlank()) return;
        try {
            JsonNode list=json.readTree(raw);
            for(int i=0;i<list.size();i++) {
                JsonNode text=list.get(i).path("description"); // character names are never translated
                if(text.isTextual() && !text.asText().isBlank()) values.put("characters."+i+".description",text.asText());
            }
        } catch(com.fasterxml.jackson.core.JsonProcessingException e) { log.warn("번역 원문 읽기 실패. code=CHARACTERS_UNREADABLE"); }
    }

    public Set<String> visible(Collection<TranslationSource> sources) {
        if(sources.isEmpty()) return Set.of();
        Map<String,List<Long>> groups=new TreeMap<>();
        for(var s:sources) groups.computeIfAbsent(s.type(),ignored->new ArrayList<>()).add(s.id());
        String owner="m.role='USER' AND m.artist_status='APPROVED' AND m.status='ACTIVE'";
        List<String> sql=new ArrayList<>(); List<Object> args=new ArrayList<>();
        for(var group:groups.entrySet()) {
            String type=group.getKey();
            String from=switch(type) {
                case "ARTIST" -> "artists t JOIN members m ON m.id=t.member_id";
                case "PROJECT", "SURVEY", "POST", "PROPOSAL" -> TABLES.get(type)+" t JOIN artists a ON a.id=t.artist_id JOIN members m ON m.id=a.member_id";
                case "INQUIRY" -> "project_inquiries t JOIN projects p ON p.id=t.project_id JOIN artists a ON a.id=p.artist_id JOIN members m ON m.id=a.member_id";
                case "REVIEW" -> "reviews t JOIN participations b ON b.id=t.participation_id JOIN projects p ON p.id=b.project_id JOIN artists a ON a.id=p.artist_id JOIN members m ON m.id=a.member_id";
                default -> throw new IllegalArgumentException("Unknown translation type");
            };
            String extra=switch(type) {
                case "PROJECT" -> " AND t.status IN ('RECRUITING','PAYMENT','PRODUCTION','SHIPPED','FAILED')";
                case "INQUIRY" -> " AND p.status IN ('RECRUITING','PAYMENT','PRODUCTION','SHIPPED','FAILED')";
                case "REVIEW" -> " AND t.hidden=false AND p.status IN ('RECRUITING','PAYMENT','PRODUCTION','SHIPPED','FAILED')";
                case "POST" -> " AND t.hidden=false";
                default -> "";
            };
            sql.add("SELECT '"+type+"' AS target_type,t.id FROM "+from+" WHERE "+owner+extra+" AND t.id IN ("
                    +String.join(",",Collections.nCopies(group.getValue().size(),"?"))+")");
            args.addAll(group.getValue());
        }
        return new HashSet<>(jdbc.query(String.join(" UNION ALL ",sql),(rs,n)->rs.getString(1)+":"+rs.getLong(2),args.toArray()));
    }
    private static String column(String field) { return field.replaceAll("([A-Z])","_$1").toLowerCase(Locale.ROOT); }
}
