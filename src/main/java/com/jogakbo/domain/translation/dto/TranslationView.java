package com.jogakbo.domain.translation.dto;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.TYPE) @Repeatable(TranslationViews.class)
public @interface TranslationView {
    String type();
    String id();
    String[] fields(); // canonical source field = dot-separated path in the already authorized response
}
