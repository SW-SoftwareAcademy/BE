package com.jogakbo.domain.translation;

import com.fasterxml.jackson.databind.*;
import com.jogakbo.domain.translation.ai.*;
import com.jogakbo.domain.translation.service.TranslationProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.web.client.RestClient;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;

class OpenAiTranslationEngineHttpTest {
    HttpServer server;
    ObjectMapper json=new ObjectMapper();
    JsonNode captured;
    String response;
    int status=200;
    OpenAiTranslationEngine engine;
    @BeforeEach void start() throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/chat/completions",exchange->{
            captured=json.readTree(exchange.getRequestBody());
            byte[] body=response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type","application/json");
            exchange.sendResponseHeaders(status,body.length); exchange.getResponseBody().write(body); exchange.close();
        }); server.start();
        var config=new TranslationProperties(); config.setModel("fixture-model");
        var output=new TranslationOutput(json,config,new DefaultResourceLoader());
        engine=new OpenAiTranslationEngine(json,config,output,RestClient.builder(),"loopback-fixture",
                "http://127.0.0.1:"+server.getAddress().getPort()+"/v1");
    }
    @AfterEach void stop() { server.stop(0); }
    @Test void structuredJsonUsesSeparateModelAndBatchesFields() throws Exception {
        String content=json.writeValueAsString(Map.of("fields",Map.of("title","title","content","body"),"sourceLanguages",Map.of("title","ko","content","ko")));
        response=json.writeValueAsString(Map.of("choices",new Object[]{Map.of("finish_reason","stop","message",Map.of("content",content))}));
        assertThat(engine.translate("en",Map.of("title","제목","content","본문"))).isEqualTo(content);
        assertThat(captured.path("model").asText()).isEqualTo("fixture-model");
        assertThat(captured.path("response_format").path("json_schema").path("schema").path("properties").path("fields").path("required").size()).isEqualTo(2);
        assertThat(captured.has("reasoning_effort")).isFalse();
    }
    @Test void reasoningEffortIsSentOnlyWhenConfigured() throws Exception {
        var config=new TranslationProperties(); config.setModel("fixture-model"); config.setReasoningEffort(" low ");
        var configured=new OpenAiTranslationEngine(json,config,new TranslationOutput(json,config,new DefaultResourceLoader()),
                RestClient.builder(),"loopback-fixture","http://127.0.0.1:"+server.getAddress().getPort()+"/v1");
        String content=json.writeValueAsString(Map.of("fields",Map.of("title","title"),"sourceLanguages",Map.of("title","ko")));
        response=json.writeValueAsString(Map.of("choices",new Object[]{Map.of("finish_reason","stop","message",Map.of("content",content))}));
        configured.translate("en",Map.of("title","제목"));
        assertThat(captured.path("reasoning_effort").asText()).isEqualTo("low");
    }
    @Test void errorsNeverLeakResponseOrCredentials() {
        status=429; response="private source and key";
        assertThatThrownBy(()->engine.translate("en",Map.of("content","원문")))
                .isInstanceOf(IllegalStateException.class).hasMessage("ENGINE_FAILED").hasNoCause();
    }
    @Test void truncatedOutputIsRejected() {
        response="{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":\"{}\"}}]}";
        assertThatThrownBy(()->engine.translate("en",Map.of("content","원문"))).hasMessage("ENGINE_FAILED");
    }
}
