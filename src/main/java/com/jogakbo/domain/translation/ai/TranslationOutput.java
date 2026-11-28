package com.jogakbo.domain.translation.ai;

import com.fasterxml.jackson.databind.*;
import com.jogakbo.domain.translation.service.TranslationProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.regex.Pattern;

@Component @RequiredArgsConstructor @Slf4j
public class TranslationOutput {
    private final ObjectMapper json;
    private final TranslationProperties config;
    private final ResourceLoader resources;
    private static final Pattern NUMBERS=Pattern.compile("[0-9]+(?:[.,:/-][0-9]+)*");
    private static final Pattern URLS=Pattern.compile("https?://[^\\s<>\"']+");
    private static final Pattern UNITS=Pattern.compile("(?i)(?<![a-z])(?:mm|cm|km|kg|ml|mg|oz|lb|inch|inches|g|m|l|KRW|USD|JPY|EUR|PHP|₩|￦|\\$|€|¥|￥|%|℃|°C|°F|㎜|㎝|㎞|㎏|㎎|㎖|ℓ|μm|µm)(?![a-z])|(?<=[0-9])\\s*(?:개월|세트|켤레|원|개|장|매|벌|일|주|년|월)");
    private static final Set<String> STRICT=Set.of("goodsSize","goodsMaterial","goodsComposition","specDescription","shipNote");
    public record Checked(String text,String sourceLanguage,String failure) {}
    public String glossary() {
        try(var stream=resources.getResource(config.getGlossary()).getInputStream()) {
            return json.readTree(stream).toString();
        } catch(Exception e) { throw new IllegalStateException("GLOSSARY_UNAVAILABLE"); }
    }
    public Map<String,Checked> validate(String language,Map<String,String> source,String raw) {
        JsonNode output;
        try { output=json.reader().with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION).readTree(raw);
            if(output==null || !output.isObject()) throw new IllegalArgumentException(); }
        catch(Exception e) { return failed(source,"INVALID_JSON"); }
        var fields=output.path("fields"); var languages=output.path("sourceLanguages");
        if(output.size()!=2 || !fields.isObject() || !languages.isObject() || fields.size()!=source.size() || languages.size()!=source.size())
            return failed(source,"MISSING_FIELDS");
        Map<String,Checked> checked=new TreeMap<>();
        for(var entry:source.entrySet()) {
            String key=entry.getKey(), text=fields.path(key).isTextual()?fields.path(key).asText():null;
            String detected=languages.path(key).asText(); String failure=null;
            if(text==null || !Set.of("ko","en","ja","other").contains(detected)) failure="MISSING_FIELDS";
            else if(text.isBlank() || text.length()>Math.max(40,entry.getValue().length()*config.getMaxLengthRatio())
                    || text.length()<entry.getValue().length()*config.getMinLengthRatio()
                    || text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65535) failure="LENGTH_RATIO";
            else if(!preserves(NUMBERS,entry.getValue(),text)) failure="NUMBERS_CHANGED";
            else if(!preserves(URLS,entry.getValue(),text)) failure="URL_CHANGED";
            else if(STRICT.contains(key) && !preserves(UNITS,entry.getValue(),text)) failure="UNITS_CHANGED";
            if(failure==null) warnGlossary(entry.getValue(),text,language);
            checked.put(key,new Checked(text,"other".equals(detected)?null:detected,failure));
        }
        return checked;
    }
    public List<String> glossaryWarnings(String source,String text,String language) {
        List<String> warnings=new ArrayList<>();
        try {
            for(JsonNode term:json.readTree(glossary())) {
                boolean present=false;
                for(String lang:List.of("ko","en","ja")) if(source.contains(term.path(lang).asText())) present=true;
                if(present && !text.toLowerCase(Locale.ROOT).contains(term.path(language).asText().toLowerCase(Locale.ROOT)))
                    warnings.add(term.path("ko").asText());
            }
        } catch(com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException("GLOSSARY_UNAVAILABLE"); }
        return warnings;
    }
    private void warnGlossary(String source,String text,String language) {
        for(String ignored:glossaryWarnings(source,text,language)) log.warn("번역 용어 불일치. code=GLOSSARY_MISMATCH language={}",language);
    }
    private static Map<String,Checked> failed(Map<String,String> source,String failure) {
        Map<String,Checked> result=new TreeMap<>(); source.keySet().forEach(k->result.put(k,new Checked(null,null,failure))); return result;
    }
    private static boolean preserves(Pattern pattern,String source,String text) {
        var matcher=pattern.matcher(source); var actual=pattern.matcher(text);
        Map<String,Integer> required=new HashMap<>(), found=new HashMap<>();
        while(matcher.find()) required.merge(matcher.group(),1,Integer::sum);
        while(actual.find()) found.merge(actual.group(),1,Integer::sum);
        return required.entrySet().stream().allMatch(e->found.getOrDefault(e.getKey(),0)>=e.getValue());
    }
}
