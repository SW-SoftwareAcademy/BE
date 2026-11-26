package com.jogakbo.domain.goodsanalysis.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jogakbo.domain.goodsanalysis.engine.Plan;
import com.jogakbo.domain.goodsanalysis.engine.PromptBuilder;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.web.client.RestClient;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.assertThat;

class QdrantReportContextSearchTest {
    final ObjectMapper json=new ObjectMapper();
    HttpServer server;
    String base;
    String metadata="{\"result\":{\"config\":{\"params\":{\"vectors\":{\"size\":3,\"distance\":\"Cosine\"}}}}}";
    String vector="{\"data\":[{\"embedding\":[0.1,0.2,0.3]}]}";
    final AtomicInteger embedCalls=new AtomicInteger();
    final List<JsonNode> queries=new java.util.concurrent.CopyOnWriteArrayList<>();
    ArrayNode points;
    int queryStatus=200;
    long delay;

    @BeforeEach void start() throws Exception {
        points=json.createArrayNode();
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/embeddings",e->{
            embedCalls.incrementAndGet();
            JsonNode body=json.readTree(e.getRequestBody());
            assertThat(body.path("model").asText()).isEqualTo("text-embedding-3-small");
            assertThat(body.path("dimensions").asInt()).isEqualTo(3);
            assertThat(body.path("input").asText()).contains("달토끼");
            assertThat(e.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer test-only");
            send(e,200,vector);
        });
        server.createContext("/collections/reports",e->{
            assertThat(e.getRequestHeaders().getFirst("api-key")).isEqualTo("qdrant-test");
            if(e.getRequestMethod().equals("GET"))send(e,200,metadata);
            else {
                queries.add(json.readTree(e.getRequestBody()));
                if(delay>0)try{Thread.sleep(delay);}catch(InterruptedException ex){Thread.currentThread().interrupt();}
                send(e,queryStatus,json.writeValueAsString(Map.of("result",Map.of("points",points))));
            }
        });
        server.start();base="http://127.0.0.1:"+server.getAddress().getPort();
    }
    @AfterEach void stop(){server.stop(0);}
    void send(com.sun.net.httpserver.HttpExchange e,int status,String text)throws java.io.IOException {
        byte[] body=text.getBytes(StandardCharsets.UTF_8);e.getResponseHeaders().set("Content-Type","application/json");
        try{e.sendResponseHeaders(status,body.length);e.getResponseBody().write(body);}finally{e.close();}
    }
    QdrantReportContextSearch client(){return new QdrantReportContextSearch(json,RestClient.builder(),"test-only",base+"/v1",base,"qdrant-test","reports","v1","text-embedding-3-small",3,2,.25,1);}
    Plan plan(){return new Plan("달토끼","노란 달에서 떡을 찧는 토끼 이야기예요.","파스텔 키링","키링","accessory",List.of("TRADITIONAL"),List.of("JP","US"),List.of(),null,List.of(),12000,5000,0,20,false);}
    ObjectNode payload(String id,String country){
        ObjectNode p=json.createObjectNode();p.put("id",id).put("approved",true).put("embeddingModel","text-embedding-3-small")
                .put("corpusVersion","v1").put("page","42").put("pdfPage",22).put("sourceSha256","a".repeat(64))
                .put("sourceTitle","2026 해외한류실태조사 요약편").put("sourceUrl","https://www.archivecenter.net/hallyuresearch/archive/srch/ArchiveNewSrchView.do?i_id=153488")
                .put("text","작품 속 캐릭터의 이야기와 외형, 콘텐츠 접근성과 번역 품질을 검토하는 보고서 본문이에요. ".repeat(2));
        p.putArray("countryCodes").add(country);return p;
    }
    void add(ObjectNode p){points.addObject().put("score",.8).set("payload",p);}

    @Test void filtersByCountryModelVersionApprovalAndDeduplicatesGlobalProse(){
        add(payload("global-one","GLOBAL"));
        List<PromptBuilder.ReportParagraph> found=client().search(plan());
        assertThat(found).hasSize(1);assertThat(found.getFirst().country()).isEqualTo("GLOBAL");
        assertThat(found.getFirst().page()).isEqualTo("42");assertThat(found.getFirst().sourceSha256()).isEqualTo("a".repeat(64));
        assertThat(embedCalls).hasValue(1);assertThat(queries).hasSize(2);
        assertThat(queries.getFirst().path("filter").path("must").toString()).contains("JP","GLOBAL","text-embedding-3-small","approved","v1");
        assertThat(queries.getFirst().path("limit").asInt()).isEqualTo(2);
        assertThat(queries.getFirst().path("score_threshold").asDouble()).isEqualTo(.25);
    }

    @Test void rejectsUnreviewedOutOfScopeWrongModelAndUntrustedSourcePayloads(){
        add(payload("wrong-country","PH"));add(payload("unapproved","GLOBAL").put("approved",false));
        add(payload("wrong-model","GLOBAL").put("embeddingModel","other"));
        add(payload("wrong-version","GLOBAL").put("corpusVersion","v2"));
        add(payload("wrong-url","GLOBAL").put("sourceUrl","javascript:alert(1)"));
        add(payload("long-text","GLOBAL").put("text","글".repeat(1201)));
        assertThat(client().search(plan())).isEmpty();
    }

    @Test void incompatibleCollectionAvoidsEmbeddingAndMalformedVectorFailsOpen(){
        metadata=metadata.replace("\"size\":3","\"size\":4");
        assertThat(client().search(plan())).isEmpty();assertThat(embedCalls).hasValue(0);
        metadata=metadata.replace("\"size\":4","\"size\":3");vector="{\"data\":[{\"embedding\":[1]}]}";
        assertThat(client().search(plan())).isEmpty();assertThat(queries).isEmpty();
    }

    @Test void queryFailureAndTimeoutDoNotBreakAnalysis(){
        queryStatus=503;assertThat(client().search(plan())).isEmpty();
        queryStatus=200;delay=1500;assertThat(client().search(plan())).isEmpty();
    }
}
