package com.jogakbo.domain.goodsanalysis.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.goodsanalysis.engine.Plan;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MysqlReportContextSearchTest {
    JdbcTemplate jdbc;
    HttpServer server;
    String base;
    String response = "{\"data\":[{\"embedding\":[1,0,0]}]}";
    int status = 200;
    final AtomicInteger calls = new AtomicInteger();

    @BeforeEach void start() throws Exception {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:report_search_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
                create table report_paragraphs (
                  id varchar(100) primary key, text_body longtext, country_codes_json longtext,
                  source_title varchar(200), source_url varchar(1000), source_file varchar(255),
                  page_label varchar(20), pdf_page int, source_sha256 varchar(64),
                  corpus_version varchar(100), embedding_model varchar(100),
                  dimensions int, approved boolean, vector_json longtext)
                """);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/embeddings", exchange -> {
            calls.incrementAndGet();
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer test-only");
            assertThat(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).contains("달토끼");
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    @AfterEach void stop() { server.stop(0); }

    MysqlReportContextSearch client(double threshold) {
        return new MysqlReportContextSearch(new ObjectMapper(), jdbc, RestClient.builder(), "test-only", base,
                "v1", "text-embedding-3-small", 3, 2, threshold, 1);
    }

    Plan plan() {
        return new Plan("달토끼", "달에서 떡을 찧는 토끼 캐릭터 이야기예요.", "파스텔 키링", "키링",
                "accessory", List.of("TRADITIONAL"), List.of("JP", "US"), List.of(), null,
                List.of(), 12000, 5000, 0, 20, false);
    }

    void add(String id, String codes, String vector, String model, String version, boolean approved, String url) {
        jdbc.update("""
                insert into report_paragraphs values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, id, "작품 속 캐릭터의 이야기와 외형, 콘텐츠 접근성과 번역 품질을 검토하는 보고서 본문이에요. ".repeat(2),
                codes, "2026 해외한류실태조사 요약편", url, "summary.pdf", "42", 22,
                "a".repeat(64), version, model, 3, approved, vector);
    }

    void add(String id, String codes, String vector) {
        add(id, codes, vector, "text-embedding-3-small", "v1", true,
                "https://www.archivecenter.net/report");
    }

    @Test void cosineAndZeroVector() {
        assertThat(MysqlReportContextSearch.cosine(new double[]{1, 0}, new double[]{0.8, 0.6}))
                .isCloseTo(0.8, org.assertj.core.data.Offset.offset(1e-12));
        assertThatThrownBy(() -> MysqlReportContextSearch.cosine(new double[]{1, 0}, new double[]{0, 0}))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void countryScoreAndGlobalDeduplication() {
        add("global", "[\"GLOBAL\"]", "[1,0,0]");
        add("jp", "[\"JP\"]", "[0.8,0.6,0]");
        add("us", "[\"US\"]", "[0.7,0.714142842854285,0]");
        add("ph", "[\"PH\"]", "[1,0,0]");
        add("low", "[\"JP\"]", "[0,1,0]");
        add("other-model", "[\"JP\"]", "[1,0,0]", "other", "v1", true, "https://www.archivecenter.net/report");
        add("other-version", "[\"JP\"]", "[1,0,0]", "text-embedding-3-small", "v2", true, "https://www.archivecenter.net/report");
        add("unapproved", "[\"JP\"]", "[1,0,0]", "text-embedding-3-small", "v1", false, "https://www.archivecenter.net/report");
        var found = client(.5).search(plan());
        assertThat(found).extracting(p -> p.id()).containsExactly("global", "jp", "us");
        assertThat(found.getFirst().country()).isEqualTo("GLOBAL");
        assertThat(found.getFirst().sourceSha256()).isEqualTo("a".repeat(64));
        assertThat(calls).hasValue(1);
    }

    @Test void minScoreAndInvalidPayloadFailEmpty() {
        add("low", "[\"GLOBAL\"]", "[0,1,0]");
        assertThat(client(.15).search(plan())).isEmpty();
        add("wrong-url", "[\"GLOBAL\"]", "[1,0,0]", "text-embedding-3-small", "v1", true, "javascript:alert(1)");
        assertThat(client(.15).search(plan())).isEmpty();
    }

    @Test void malformedVectorAndProviderFailureFailEmpty() {
        add("bad", "[\"GLOBAL\"]", "[1]");
        assertThat(client(.15).search(plan())).isEmpty();
        jdbc.update("delete from report_paragraphs");
        add("good", "[\"GLOBAL\"]", "[1,0,0]");
        response = "{\"data\":[{\"embedding\":[1]}]}";
        assertThat(client(.15).search(plan())).isEmpty();
        response = "{\"data\":[{\"embedding\":[1,0,0]}]}";
        status = 503;
        assertThat(client(.15).search(plan())).isEmpty();
    }

    @Test void reviewedCorpusLoadsFromIsolatedMysqlAndReturnsOriginalReferences() {
        String url = System.getenv("REPORT_TEST_MYSQL_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(), "isolated MySQL URL not configured");
        var mysql = new JdbcTemplate(new DriverManagerDataSource(url,
                System.getenv().getOrDefault("REPORT_TEST_MYSQL_USER", "root"),
                System.getenv().getOrDefault("REPORT_TEST_MYSQL_PASSWORD", "")));
        assertThat(mysql.queryForObject("select count(*) from report_paragraphs", Integer.class)).isEqualTo(11);
        String id = "hallyu-cb67f51ebd087e49254440c7";
        String stored = mysql.queryForObject("select vector_json from report_paragraphs where id = ?", String.class, id);
        response = "{\"data\":[{\"embedding\":" + stored + "}]}";
        var search = new MysqlReportContextSearch(new ObjectMapper(), mysql, RestClient.builder(), "test-only", base,
                "hallyu-2026-summary-v1", "text-embedding-3-small", 1536, 2, .15, 1);
        var found = search.search(plan());
        assertThat(found).isNotEmpty();
        assertThat(found.getFirst().id()).isEqualTo(id);
        assertThat(found.getFirst().country()).isEqualTo("GLOBAL");
        assertThat(found.getFirst().sourceSha256()).isEqualTo("e0fd341ff605c67587833f50a24c8a0e3bea56e63a3aff1abf3a1e2a87cdee20");
    }
}
