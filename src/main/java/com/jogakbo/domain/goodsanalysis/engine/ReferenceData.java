package com.jogakbo.domain.goodsanalysis.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * data-processor가 만든 참조 데이터와 프롬프트 원문(src/main/resources/jogakbichaek). 시작할 때 한 번 읽는다.
 */
public final class ReferenceData {
    private static final String BASE = "jogakbichaek/";
    private final JsonNode segments;
    private final JsonNode genres;
    private final JsonNode patterns;
    private final String mainSystem;
    private final String precheckSystem;
    private final JsonNode mainSchema;
    private final JsonNode precheckSchema;
    private final List<String> patternLines;
    private final String version;

    private ReferenceData(ObjectMapper json) {
        try {
            String seg = text("segments.json"), gen = text("genre_segments.json"), pat = text("pattern_subcategories.json");
            segments = json.readTree(seg);
            genres = json.readTree(gen);
            patterns = json.readTree(pat);
            mainSchema = json.readTree(text("main-schema.json"));
            precheckSchema = json.readTree(text("precheck-schema.json"));
            precheckSystem = text("precheck-system.txt");
            List<String> lines = new ArrayList<>();
            for (JsonNode p : patterns.path("subcategories")) {
                lines.add(p.path("id").asText() + " | " + p.path("category").asText() + "/" + p.path("subcategory").asText()
                        + " | " + (p.path("meaning").isTextual() ? p.path("meaning").asText() : "None"));
            }
            patternLines = List.copyOf(lines);
            mainSystem = text("main-system.txt").replace("{pattern_dictionary}", String.join("\n", patternLines));
            version = sha256(seg + gen + pat).substring(0, 16);
        } catch (IOException e) {
            throw new IllegalStateException("조각비책 참조 데이터를 읽을 수 없습니다.", e);
        }
    }

    public static ReferenceData load(ObjectMapper json) {
        return new ReferenceData(json);
    }

    public JsonNode segmentCountry(String code) {
        return segments.path("countries").path(code);
    }

    public JsonNode genreCountry(String code) {
        for (JsonNode c : genres.path("targetCountries")) {
            if (c.asText().equals(code)) return genres.path("countries").path(code);
        }
        return null;
    }

    public String genreName(String genre) {
        return genres.path("genres").path(genre).asText();
    }

    public JsonNode pattern(String id) {
        for (JsonNode p : patterns.path("subcategories")) {
            if (p.path("id").asText().equals(id)) return p;
        }
        return null;
    }

    public JsonNode patternSources() {
        return patterns.path("source");
    }

    public JsonNode segmentSource() {
        return segments.path("source");
    }

    public String mainSystem() { return mainSystem; }
    public String precheckSystem() { return precheckSystem; }
    public JsonNode mainSchema() { return mainSchema; }
    public JsonNode precheckSchema() { return precheckSchema; }
    public String version() { return version; }

    private static String text(String file) throws IOException {
        try (InputStream in = ReferenceData.class.getClassLoader().getResourceAsStream(BASE + file)) {
            if (in == null) throw new IOException("missing resource " + BASE + file);
            // 체크아웃 설정(core.autocrlf)에 따라 CRLF가 될 수 있어 LF로 맞춘다. 프롬프트 원문과 데이터 버전이 OS와 상관없이 같아진다.
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
