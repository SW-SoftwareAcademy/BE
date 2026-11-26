package com.jogakbo.domain.goodsanalysis.engine;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class ScopeGateTest {
    final ObjectMapper json=new ObjectMapper();
    Plan plan(){return new Plan("백일의 낭군님 엽서","한국 드라마 백일의 낭군님의 한복 장면을 그린 엽서", "벚꽃 로맨스", "엽서","other", List.of("DRAMA_FILM","KPOP"),List.of("JP","US"),List.of("age20s","age30s"),null,List.of(),null,null,null,null,false);}
    ObjectNode pre(){ObjectNode n=json.createObjectNode();n.putObject("scope").put("decision","IN_SCOPE").putArray("supports").addObject().put("category","drama").put("quote","백일의 낭군님");return n;}
    @Test void onlySourceAnchoredWhitelistedScopeCanPass(){
        assertThat(ScopeGate.validate(pre(),plan())).isEmpty();
        ObjectNode invalid=pre();((ObjectNode)invalid.path("scope").path("supports").get(0)).put("quote","입력에 없는 근거");
        assertThat(ScopeGate.validate(invalid,plan())).contains("scope: 입력에 없는 연결 근거");
        assertThatThrownBy(()->ScopeGate.apply(invalid,plan())).isInstanceOf(IllegalArgumentException.class);
        ((ObjectNode)invalid.path("scope").path("supports").get(0)).put("category","bogus").put("quote","백일의 낭군님");
        assertThat(ScopeGate.validate(invalid,plan())).isNotEmpty();
    }
    @Test void rejectedAndMissingClassificationsCannotReachEvidence(){
        assertThat(ScopeGate.validate(json.createObjectNode(),plan())).isNotEmpty();
        ObjectNode rejected=pre();((ObjectNode)rejected.path("scope")).put("decision","OUT_OF_SCOPE").putArray("supports");
        assertThat(ScopeGate.validate(rejected,plan())).isEmpty();
        assertThatThrownBy(()->ScopeGate.apply(rejected,plan())).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void dramaCannotBorrowFilmOrMusicMetricsOrOverwriteTheSavedPlan() throws Exception {
        Plan original=plan(), applied=ScopeGate.apply(pre(),original);
        assertThat(original.contentGenres()).containsExactly("DRAMA_FILM","KPOP");
        assertThat(applied.contentGenres()).containsExactly("DRAMA_FILM");
        assertThat(applied.withTarget(List.of("age20s"),null,true).surveyGenres()).containsExactly("drama");
        ReferenceData ref=ReferenceData.load(json);
        assertThat(CheckRules.markets(ref,applied)).allSatisfy(m->assertThat(m.metricLabel()).contains("드라마").doesNotContain("영화","음악"));
        CheckRules.evaluate(ref,applied).byCountry().values().forEach(hits->
                assertThat(hits).allSatisfy(h->assertThat(h.id()).doesNotContain("-film","-music")));
        var built=PromptBuilder.build(ref,applied,CheckRules.evaluate(ref,applied),null,null);
        var schema=PromptBuilder.outputSchema(ref.mainSchema(),built);
        var variants=schema.path("schema").path("properties").path("conceptAdvices").path("items").path("anyOf");
        assertThat(variants).hasSize(2);
        for(var variant:variants) {
            String country=variant.path("properties").path("countryCode").path("enum").get(0).asText();
            var allowed=variant.path("properties").path("usedIds").path("items").path("enum");
            assertThat(allowed).hasSize(built.countries().get(country).size());
            for(var id:allowed) assertThat(built.countries().get(country)).anyMatch(h->h.id().equals(id.asText()));
        }
    }
    @Test void unsupportedDesignDoesNotGetCharacterExperienceFallback() throws Exception {
        ObjectNode n=pre();((ObjectNode)n.path("scope").path("supports").get(0)).put("category","KOREAN_DESIGN");
        Plan applied=ScopeGate.apply(n,plan());ReferenceData ref=ReferenceData.load(json);
        assertThat(CheckRules.markets(ref,applied)).isEmpty();
        CheckRules.evaluate(ref,applied).byCountry().values().forEach(hits->assertThat(hits)
                .allSatisfy(h->assertThat(h.id()).doesNotContain("-R1-","traditionalCulture")));
    }
    @Test void generatedClaimsCannotReintroduceUnapprovedSurveyGenre() {
        ObjectNode out=json.createObjectNode();out.put("planning","한국 영화 경험률을 참고해요.");
        assertThat(QualityValidator.validate(out,ScopeGate.apply(pre(),plan())))
                .contains("quality: 허용하지 않은 조사 장르 film");
    }
}
