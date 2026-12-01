package com.jogakbo.domain.goodsanalysis.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.goodsanalysis.engine.Plan;
import com.jogakbo.domain.goodsanalysis.engine.PromptBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Public report prose only; numeric evidence remains in the deterministic rules. */
@Component
@ConditionalOnProperty(name = "app.goods-analysis.reports.enabled", havingValue = "true")
class MysqlReportContextSearch implements ReportContextSearch {
    private static final long RELOAD_NANOS = Duration.ofMinutes(1).toNanos();
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final RestClient embeddings;
    private final String openAiKey;
    private final String model;
    private final String corpusVersion;
    private final int dimensions;
    private final int perCountry;
    private final double minScore;
    private volatile List<Paragraph> cached = List.of();
    private volatile long loadedAt;

    MysqlReportContextSearch(ObjectMapper json, JdbcTemplate jdbc, RestClient.Builder builder,
            @Value("${app.openai.api-key:}") String openAiKey,
            @Value("${app.openai.base-url:https://api.openai.com/v1}") String openAiBase,
            @Value("${app.goods-analysis.reports.corpus-version:hallyu-2026-summary-v1}") String corpusVersion,
            @Value("${app.goods-analysis.reports.embedding-model:text-embedding-3-small}") String model,
            @Value("${app.goods-analysis.reports.dimensions:1536}") int dimensions,
            @Value("${app.goods-analysis.reports.per-country:2}") int perCountry,
            @Value("${app.goods-analysis.reports.min-score:0.15}") double minScore,
            @Value("${app.goods-analysis.reports.timeout-seconds:5}") long timeout) {
        if (dimensions < 1 || dimensions > 3072 || perCountry < 1 || perCountry > 3 || timeout < 1 || timeout > 15
                || !Double.isFinite(minScore) || minScore < 0 || minScore > 1) {
            throw new IllegalArgumentException("Invalid report search configuration");
        }
        this.json = json; this.jdbc = jdbc; this.openAiKey = openAiKey;
        this.model = model; this.corpusVersion = corpusVersion; this.dimensions = dimensions;
        this.perCountry = perCountry; this.minScore = minScore;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(timeout)).build());
        factory.setReadTimeout(Duration.ofSeconds(timeout));
        this.embeddings = builder.clone().baseUrl(openAiBase).requestFactory(factory).build();
    }

    @Override
    public List<PromptBuilder.ReportParagraph> search(Plan plan) {
        if (openAiKey == null || openAiKey.isBlank()) return List.of();
        try {
            List<Paragraph> paragraphs = snapshot();
            if (paragraphs.isEmpty()) return List.of();
            String query = String.join("\n", plan.name(), plan.description(), plan.concept() == null ? "" : plan.concept(),
                    plan.goods(), String.join(",", plan.contentGenres()));
            JsonNode response = embeddings.post().uri("/embeddings")
                    .header("Authorization", "Bearer " + openAiKey).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", model, "input", query, "dimensions", dimensions, "encoding_format", "float"))
                    .retrieve().body(JsonNode.class);
            double[] queryVector = vector(response == null ? null : response.path("data").path(0).path("embedding"));
            Map<String, PromptBuilder.ReportParagraph> found = new LinkedHashMap<>();
            for (String country : plan.countries()) {
                if (!Set.of("JP", "US", "PH").contains(country)) continue;
                List<Scored> ranked = new ArrayList<>();
                for (Paragraph p : paragraphs) {
                    if (!p.countries.contains(country) && !p.countries.contains("GLOBAL")) continue;
                    double score = cosine(queryVector, p.vector);
                    if (score >= minScore) ranked.add(new Scored(p, score));
                }
                ranked.sort(Comparator.comparingDouble(Scored::score).reversed().thenComparing(s -> s.paragraph.id));
                for (int i = 0; i < Math.min(perCountry, ranked.size()); i++) {
                    Paragraph p = ranked.get(i).paragraph;
                    String scope = p.countries.contains("GLOBAL") ? "GLOBAL" : country;
                    found.putIfAbsent(p.id, new PromptBuilder.ReportParagraph(scope, p.page, p.text, p.id,
                            p.sourceTitle, p.sourceUrl, p.pdfPage, corpusVersion, p.sourceSha256));
                }
            }
            return List.copyOf(found.values());
        } catch (Exception ignored) {
            // Provider and DB exceptions can include private plans or credentials.
            return List.of();
        }
    }

    private List<Paragraph> snapshot() throws Exception {
        long now = System.nanoTime();
        if (loadedAt != 0 && now - loadedAt < RELOAD_NANOS) return cached;
        synchronized (this) {
            now = System.nanoTime();
            if (loadedAt != 0 && now - loadedAt < RELOAD_NANOS) return cached;
            try {
                List<Paragraph> rows = jdbc.query("""
                        select id, text_body, country_codes_json, source_title, source_url, page_label,
                               pdf_page, source_sha256, corpus_version, embedding_model, dimensions, approved, vector_json
                        from report_paragraphs where approved = true and embedding_model = ? and corpus_version = ?
                        """, (rs, index) -> parse(rs.getString("id"), rs.getString("text_body"),
                        rs.getString("country_codes_json"), rs.getString("source_title"), rs.getString("source_url"),
                        rs.getString("page_label"), rs.getInt("pdf_page"), rs.getString("source_sha256"),
                        rs.getString("corpus_version"), rs.getString("embedding_model"), rs.getInt("dimensions"),
                        rs.getBoolean("approved"), rs.getString("vector_json")), model, corpusVersion);
                cached = List.copyOf(rows);
            } catch (Exception failure) {
                cached = List.of();
            }
            loadedAt = now;
            return cached;
        }
    }

    private Paragraph parse(String id, String text, String codes, String title, String url, String page, int pdfPage,
            String sha, String version, String embeddingModel, int size, boolean approved, String vectorJson) {
        if (!approved || !model.equals(embeddingModel) || !corpusVersion.equals(version) || size != dimensions
                || text == null || text.length() < 40 || text.length() > 1200
                || id == null || !id.matches("[A-Za-z0-9_-]{1,100}")
                || page == null || !page.matches("[0-9]{1,4}(-[0-9]{1,4})?")
                || sha == null || !sha.matches("[a-f0-9]{64}") || title == null || title.isBlank()
                || title.length() > 200 || pdfPage < 1) throw new IllegalArgumentException("Invalid report metadata");
        URI source = URI.create(url);
        if (!"https".equals(source.getScheme()) || !"www.archivecenter.net".equals(source.getHost())
                || source.getUserInfo() != null) throw new IllegalArgumentException("Invalid report source");
        JsonNode countriesNode;
        JsonNode storedVector;
        try {
            countriesNode = json.readTree(codes);
            storedVector = json.readTree(vectorJson);
        } catch (Exception error) {
            throw new IllegalArgumentException("Invalid report JSON");
        }
        if (!countriesNode.isArray() || countriesNode.isEmpty()) throw new IllegalArgumentException("Invalid country scope");
        List<String> countries = new ArrayList<>();
        for (JsonNode code : countriesNode) {
            if (!code.isTextual() || !Set.of("JP", "US", "PH", "GLOBAL").contains(code.asText()))
                throw new IllegalArgumentException("Invalid country scope");
            countries.add(code.asText());
        }
        return new Paragraph(id, text, List.copyOf(countries), title, url, page, pdfPage, sha, vector(storedVector));
    }

    private double[] vector(JsonNode values) {
        if (values == null || !values.isArray() || values.size() != dimensions) throw new IllegalArgumentException("Invalid vector");
        double[] result = new double[dimensions];
        for (int i = 0; i < dimensions; i++) {
            JsonNode value = values.get(i);
            if (!value.isNumber() || !Double.isFinite(value.asDouble())) throw new IllegalArgumentException("Invalid vector");
            result[i] = value.asDouble();
        }
        return result;
    }

    static double cosine(double[] a, double[] b) {
        if (a.length != b.length || a.length == 0) throw new IllegalArgumentException("Invalid vector size");
        double dot = 0, aa = 0, bb = 0;
        for (int i = 0; i < a.length; i++) {
            if (!Double.isFinite(a[i]) || !Double.isFinite(b[i])) throw new IllegalArgumentException("Invalid vector");
            dot += a[i] * b[i]; aa += a[i] * a[i]; bb += b[i] * b[i];
        }
        if (aa == 0 || bb == 0 || !Double.isFinite(dot)) throw new IllegalArgumentException("Zero vector");
        return dot / Math.sqrt(aa * bb);
    }

    private record Paragraph(String id, String text, List<String> countries, String sourceTitle,
                             String sourceUrl, String page, int pdfPage, String sourceSha256, double[] vector) {}
    private record Scored(Paragraph paragraph, double score) {}
}
