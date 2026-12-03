package com.jogakbo.domain.translation.dto;
import java.lang.annotation.*;
/** 한 응답 칸에 번역 대상이 둘 이상일 때 {@link TranslationView} 를 겹쳐 붙이는 묶음. */
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.TYPE)
public @interface TranslationViews {
    TranslationView[] value();
}
