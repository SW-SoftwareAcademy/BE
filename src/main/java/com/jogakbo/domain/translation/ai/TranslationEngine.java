package com.jogakbo.domain.translation.ai;
import java.util.Map;
public interface TranslationEngine {
    String translate(String language, Map<String,String> fields);
    String model();
}
