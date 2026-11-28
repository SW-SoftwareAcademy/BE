package com.jogakbo.domain.translation.service;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import java.util.*;

@Getter @Setter @Component
@ConfigurationProperties(prefix = "translation")
public class TranslationProperties {
    private boolean enabled;
    private Map<String, Boolean> targets = new HashMap<>();
    private Map<String, Integer> fieldLimits = new HashMap<>();
    private int maxCharacters = 5000;
    private int dailyCalls = 100;
    private int batchSize = 10;
    private int maxAttempts = 3;
    private int retrySeconds = 60;
    private int leaseSeconds = 180;
    private int timeoutSeconds = 60;
    private int maxOutputTokens = 6000;
    private double maxLengthRatio = 6;
    private double minLengthRatio = 0.1;
    private String model = "";
    private String reasoningEffort = "";
    private String glossary = "classpath:translation-glossary.json";
    public boolean allows(String type) { return enabled && targets.getOrDefault(type.toLowerCase(Locale.ROOT), true); }
    public int limit(String type, String field) {
        return Math.max(0, fieldLimits.getOrDefault(type.toLowerCase(Locale.ROOT) + "." + field, maxCharacters));
    }
}
