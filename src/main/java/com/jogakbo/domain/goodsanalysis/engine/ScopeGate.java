package com.jogakbo.domain.goodsanalysis.engine;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

/** Validates semantic source anchors and restricts the evidence available to generation. */
public final class ScopeGate {
    private ScopeGate() {}
    private static final Set<String> CATEGORIES=Set.of("ORIGINAL_CHARACTER","TRADITIONAL","K_LIFESTYLE","music","drama","film","webtoon","animation","game","KOREAN_DESIGN");
    public static List<String> validate(JsonNode out, Plan p) {
        JsonNode s=out.path("scope"), a=s.path("supports");String d=s.path("decision").asText();
        if(!Set.of("IN_SCOPE","OUT_OF_SCOPE","NEEDS_DETAILS").contains(d)||!a.isArray())return List.of("scope: 판정 형식 오류");
        if(("IN_SCOPE".equals(d)&&(a.isEmpty()||a.size()>5))||(!"IN_SCOPE".equals(d)&&!a.isEmpty()))return List.of("scope: 근거 개수 오류");
        String source=String.join(" ",p.name(),p.description(),p.concept()==null?"":p.concept());
        for(JsonNode i:a){String q=i.path("quote").asText();int n=q.strip().codePointCount(0,q.strip().length());
            if(!CATEGORIES.contains(i.path("category").asText())||!i.path("quote").isTextual()||n<2||n>150||!source.contains(q))return List.of("scope: 입력에 없는 연결 근거");}
        return List.of();
    }
    public static Plan apply(JsonNode out, Plan p) {
        if(!validate(out,p).isEmpty()||!"IN_SCOPE".equals(out.path("scope").path("decision").asText()))throw new IllegalArgumentException("Scope has not passed");
        Set<String> chips=new LinkedHashSet<>(), genres=new LinkedHashSet<>();
        for(JsonNode i:out.path("scope").path("supports")){String c=i.path("category").asText();switch(c){
            case "music" -> {chips.add("KPOP");genres.add(c);}
            case "drama","film" -> {chips.add("DRAMA_FILM");genres.add(c);}
            case "webtoon","animation" -> {chips.add("WEBTOON_ANIMATION");genres.add(c);}
            case "game" -> {chips.add("GAME");genres.add(c);}
            case "KOREAN_DESIGN" -> chips.add("OTHER");default -> chips.add(c);
        }}
        return new Plan(p.name(),p.description(),p.concept(),p.goods(),p.goodsCategory(),List.copyOf(chips),p.countries(),p.targetAges(),p.targetGender(),p.motifTags(),p.salePrice(),p.unitCost(),p.moldCost(),p.minQuantity(),p.targetInferred(),List.copyOf(genres));
    }
}
