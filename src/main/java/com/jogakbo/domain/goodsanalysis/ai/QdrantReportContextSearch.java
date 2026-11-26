package com.jogakbo.domain.goodsanalysis.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.goodsanalysis.engine.Plan;
import com.jogakbo.domain.goodsanalysis.engine.PromptBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;

/** Public report context only. Numeric evidence remains exclusively in the deterministic rules. */
@Component
@ConditionalOnProperty(name = "app.goods-analysis.reports.enabled", havingValue = "true")
class QdrantReportContextSearch implements ReportContextSearch {
    private final ObjectMapper json;
    private final RestClient embeddings;
    private final RestClient qdrant;
    private final String openAiKey;
    private final String qdrantKey;
    private final String model;
    private final String collection;
    private final String corpusVersion;
    private final int dimensions;
    private final int perCountry;
    private final double minScore;

    QdrantReportContextSearch(ObjectMapper json, RestClient.Builder builder,
            @Value("${app.openai.api-key:}") String openAiKey,
            @Value("${app.openai.base-url:https://api.openai.com/v1}") String openAiBase,
            @Value("${app.goods-analysis.reports.qdrant-url:http://127.0.0.1:6333}") String qdrantUrl,
            @Value("${app.goods-analysis.reports.qdrant-api-key:}") String qdrantKey,
            @Value("${app.goods-analysis.reports.collection:jogakbichaek_reports_v1}") String collection,
            @Value("${app.goods-analysis.reports.corpus-version:hallyu-2026-summary-v1}") String corpusVersion,
            @Value("${app.goods-analysis.reports.embedding-model:text-embedding-3-small}") String model,
            @Value("${app.goods-analysis.reports.dimensions:1536}") int dimensions,
            @Value("${app.goods-analysis.reports.per-country:2}") int perCountry,
            @Value("${app.goods-analysis.reports.min-score:0.15}") double minScore,
            @Value("${app.goods-analysis.reports.timeout-seconds:5}") long timeout) {
        if (!collection.matches("[A-Za-z0-9_-]{1,80}") || dimensions < 1 || dimensions > 3072
                || perCountry < 1 || perCountry > 3 || timeout < 1 || timeout > 15 || !Double.isFinite(minScore) || minScore < 0 || minScore > 1) {
            throw new IllegalArgumentException("Invalid report search configuration");
        }
        this.json=json; this.openAiKey=openAiKey; this.qdrantKey=qdrantKey; this.collection=collection;
        this.corpusVersion=corpusVersion; this.model=model; this.dimensions=dimensions;
        this.perCountry=perCountry; this.minScore=minScore;
        this.embeddings=client(builder,openAiBase,timeout);
        this.qdrant=client(builder,qdrantUrl,timeout);
    }

    private static RestClient client(RestClient.Builder builder, String base, long seconds) {
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(seconds)).build());
        factory.setReadTimeout(Duration.ofSeconds(seconds));
        return builder.clone().baseUrl(base).requestFactory(factory).build();
    }

    @Override
    public List<PromptBuilder.ReportParagraph> search(Plan plan) {
        if (openAiKey == null || openAiKey.isBlank()) return List.of();
        try {
            // Reject incompatible collections before paying for a query embedding.
            JsonNode config=qdrant.get().uri("/collections/{name}",collection).headers(h->{if(!qdrantKey.isBlank())h.set("api-key",qdrantKey);})
                    .retrieve().body(JsonNode.class);
            JsonNode vector=config == null ? null : config.path("result").path("config").path("params").path("vectors");
            if (vector == null || vector.path("size").asInt() != dimensions || !"Cosine".equals(vector.path("distance").asText())) return List.of();
            String query=String.join("\n",plan.name(),plan.description(),plan.concept()==null?"":plan.concept(),plan.goods(),String.join(",",plan.contentGenres()));
            JsonNode response=post(embeddings,"/embeddings",Map.of("model",model,"input",query,"dimensions",dimensions,"encoding_format","float"),openAiKey,true);
            JsonNode embedding=response == null ? null : response.path("data").path(0).path("embedding");
            if (embedding == null || !embedding.isArray() || embedding.size()!=dimensions) return List.of();
            for (JsonNode n:embedding) if(!n.isNumber() || !Double.isFinite(n.asDouble())) return List.of();
            Map<String,PromptBuilder.ReportParagraph> found=new LinkedHashMap<>();
            for(String country:plan.countries()) {
                if(!Set.of("JP","US","PH").contains(country))continue;
                List<Object> must=List.of(match("countryCodes",List.of(country,"GLOBAL")),match("embeddingModel",model),
                        match("corpusVersion",corpusVersion),match("approved",true));
                var request=Map.of("query",embedding,"filter",Map.of("must",must),"limit",perCountry,
                        "score_threshold",minScore,"with_payload",true,"with_vector",false);
                JsonNode result=post(qdrant,"/collections/"+collection+"/points/query",request,qdrantKey,false);
                if(result == null)continue;
                for(JsonNode point:result.path("result").path("points")) {
                    JsonNode p=point.path("payload");
                    if(!validPayload(p,country))continue;
                    String id=p.path("id").asText();
                    String scope=p.path("countryCodes").toString().contains("\"GLOBAL\"")?"GLOBAL":country;
                    found.putIfAbsent(id,new PromptBuilder.ReportParagraph(scope,p.path("page").asText(),p.path("text").asText(),
                            id,p.path("sourceTitle").asText(),p.path("sourceUrl").asText(),p.path("pdfPage").asInt(),corpusVersion,p.path("sourceSha256").asText()));
                }
            }
            return List.copyOf(found.values());
        } catch(Exception ignored) {
            // Do not log provider exceptions: query strings, credentials or unpublished plans may be included.
            return List.of();
        }
    }

    private boolean validPayload(JsonNode p,String country) {
        String text=p.path("text").asText(),url=p.path("sourceUrl").asText();
        if(!p.path("approved").asBoolean() || !model.equals(p.path("embeddingModel").asText())
                || !corpusVersion.equals(p.path("corpusVersion").asText()) || text.length()<40 || text.length()>1200
                || !p.path("id").asText().matches("[A-Za-z0-9_-]{1,100}") || !p.path("page").asText().matches("[0-9]{1,4}(-[0-9]{1,4})?")
                || !p.path("sourceSha256").asText().matches("[a-f0-9]{64}")
                || p.path("sourceTitle").asText().isBlank() || p.path("sourceTitle").asText().length()>200 || p.path("pdfPage").asInt()<1)return false;
        boolean inScope=false;
        for(JsonNode c:p.path("countryCodes"))if(country.equals(c.asText())||"GLOBAL".equals(c.asText()))inScope=true;
        try { var u=URI.create(url);if(!"https".equals(u.getScheme()) || !"www.archivecenter.net".equals(u.getHost()) || u.getUserInfo()!=null)return false; }
        catch(IllegalArgumentException e){return false;}
        return inScope;
    }

    private static Map<String,Object> match(String key,Object value) {
        return Map.of("key",key,"match",value instanceof List<?>?Map.of("any",value):Map.of("value",value));
    }

    private JsonNode post(RestClient client,String path,Object body,String key,boolean bearer) throws Exception {
        byte[] bytes=json.writeValueAsBytes(body);
        return client.post().uri(path).headers(h->{if(key!=null&&!key.isBlank())h.set(bearer?"Authorization":"api-key",bearer?"Bearer "+key:key);})
                .contentType(MediaType.APPLICATION_JSON).contentLength(bytes.length).body(bytes).retrieve().body(JsonNode.class);
    }
}
