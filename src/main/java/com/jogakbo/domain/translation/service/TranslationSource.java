package com.jogakbo.domain.translation.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

public record TranslationSource(String type, long id, Map<String, String> fields) {
    public TranslationSource { fields = Collections.unmodifiableMap(new TreeMap<>(fields)); }
    public String key() { return type + ":" + id; }
    public static String language(String requested) { return "fil".equals(requested) ? "en" : requested; }
    public static String hash(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    // Script heuristic, not a confidence score. Uncertain and mixed text is delegated to the engine.
    public static String detect(String text) {
        int ko=0, ja=0, han=0, latin=0;
        for (int c : text.codePoints().toArray()) {
            var script=Character.UnicodeScript.of(c);
            switch (script) {
                case HANGUL -> ko++;
                case HIRAGANA, KATAKANA -> ja++;
                case HAN -> han++;
                case LATIN -> latin++;
                default -> { }
            }
        }
        if (ko > 0 && ko >= ja + han + latin) return "ko";
        if (ja > 0 && ja + han >= ko + latin) return "ja";
        if (han > 0 && ko + ja + latin == 0) return null; // Chinese is not assumed Japanese.
        // Latin script also includes Filipino and many other languages; it cannot establish English.
        return null;
    }
}
