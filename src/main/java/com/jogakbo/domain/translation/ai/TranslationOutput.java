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
    private static final Pattern UNITS=Pattern.compile("(?i)(?<![a-z])(?:mm|cm|km|kg|ml|mg|oz|lb|inch|inches|g|m|l|KRW|USD|JPY|EUR|PHP|₩|￦|\\$|€|¥|￥|%|℃|°C|°F|㎜|㎝|㎞|㎏|㎎|㎖|ℓ|μm|µm)(?![a-z])");
    // Korean counters cannot survive translation literally ("1세트" -> "1 set"), so each one needs its target-language word instead.
    private static final Pattern KOREAN_UNITS=Pattern.compile("([0-9]+)\\s*(개월|세트|켤레|원|개|장|매|벌|일|주|년|월)");
    private static final Pattern KOREAN_MONTH=Pattern.compile("(?<![0-9])([0-9]{1,2})\\s*월");
    private static final Pattern MONTH_NAMES=Pattern.compile("(?i)\\b(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\b");
    private static final List<String> MONTHS=List.of("jan","feb","mar","apr","may","jun","jul","aug","sep","oct","nov","dec");
    // Plain counters (개/장/매/벌) carry no meaning beyond the number, which the number check already keeps.
    private static final Set<String> PLAIN_COUNTERS=Set.of("개","장","매","벌");
    private static final Map<String,Map<String,Pattern>> UNIT_WORDS=Map.of(
            "세트",Map.of("en",word("sets?"),"ja",Pattern.compile("セット|組")),
            "켤레",Map.of("en",word("pairs?"),"ja",Pattern.compile("足|組|ペア")),
            "원",Map.of("en",Pattern.compile("(?i)\\bKRW\\b|\\bwons?\\b|₩|￦"),"ja",Pattern.compile("ウォン|KRW|₩|￦")),
            "개월",Map.of("en",word("months?"),"ja",Pattern.compile("[ヶかカケヵ箇]月")),
            "주",Map.of("en",word("weeks?|wks?"),"ja",Pattern.compile("週")),
            "일",Map.of("en",word("days?"),"ja",Pattern.compile("日")),
            "년",Map.of("en",word("years?|yrs?"),"ja",Pattern.compile("年")),
            "월",Map.of("en",MONTH_NAMES,"ja",Pattern.compile("(?<![ヶかカケヵ箇])月")));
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
            else if(!keepsNumbers(entry.getValue(),text)) failure="NUMBERS_CHANGED";
            else if(!covers(count(URLS,entry.getValue()),count(URLS,text))) failure="URL_CHANGED";
            else if(STRICT.contains(key) && (!covers(count(UNITS,entry.getValue()),count(UNITS,text))
                    || !keepsKoreanUnits(language,entry.getValue(),text))) failure="UNITS_CHANGED";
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
    private static Pattern word(String alternatives) { return Pattern.compile("(?i)\\b(?:"+alternatives+")\\b"); }
    private static Map<String,Integer> count(Pattern pattern,String text) {
        Map<String,Integer> counts=new HashMap<>(); var matcher=pattern.matcher(text);
        while(matcher.find()) counts.merge(matcher.group(),1,Integer::sum);
        return counts;
    }
    private static boolean covers(Map<String,Integer> required,Map<String,Integer> found) {
        return required.entrySet().stream().allMatch(e->found.getOrDefault(e.getKey(),0)>=e.getValue());
    }
    /** A month name may stand in for the digits of a Korean calendar month only ("12월" -> "December"), never for other numbers. */
    private static boolean keepsNumbers(String source,String text) {
        Map<String,Integer> found=count(NUMBERS,text); Map<Integer,Integer> names=new HashMap<>();
        var named=MONTH_NAMES.matcher(text);
        while(named.find()) names.merge(MONTHS.indexOf(named.group().substring(0,3).toLowerCase(Locale.ROOT))+1,1,Integer::sum);
        var months=KOREAN_MONTH.matcher(source);
        while(months.find()) {
            int month=Integer.parseInt(months.group(1));
            if(names.getOrDefault(month,0)>0) { names.merge(month,-1,Integer::sum); found.merge(months.group(1),1,Integer::sum); }
        }
        return covers(count(NUMBERS,source),found);
    }
    private static boolean keepsKoreanUnits(String language,String source,String text) {
        var units=KOREAN_UNITS.matcher(source); int monthEnd=-1;
        while(units.find()) {
            String unit=units.group(2);
            // English writes calendar days and years without a unit word ("12월 3일" -> "December 3", "2026년" -> "2026").
            boolean calendar="일".equals(unit) && monthEnd>=0 && source.substring(monthEnd,units.start()).isBlank()
                    || "년".equals(unit) && units.group(1).length()==4;
            if("월".equals(unit)) monthEnd=units.end();
            if(PLAIN_COUNTERS.contains(unit) || calendar && "en".equals(language) || text.contains(unit)) continue;
            var accepted=UNIT_WORDS.get(unit).get(language);
            if(accepted==null || !accepted.matcher(text).find()) return false;
        }
        return true;
    }
}
