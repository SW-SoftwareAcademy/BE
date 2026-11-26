package com.jogakbo.global.config;

import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.core.jackson.TypeNameResolver;
import org.springframework.util.ReflectionUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 안쪽 타입의 Swagger 스키마 이름을 바깥 타입 이름과 이어 붙여 짓는다(예: TicketList.Item → TicketListItem).
 * springdoc 기본값은 클래스 단순 이름이라 서로 다른 Item·Detail·Result가 한 스키마로 합쳐졌다.
 * {@code @Schema(name)}을 직접 준 타입은 그 이름을 그대로 쓴다.
 */
public final class NestedSchemaNames extends TypeNameResolver {
    public static final NestedSchemaNames INSTANCE = new NestedSchemaNames();
    private static final String APP_PACKAGE = "com.jogakbo.";

    private NestedSchemaNames() {}

    @Override
    protected String getNameOfClass(Class<?> type) {
        if (!type.getName().startsWith(APP_PACKAGE)) {
            return super.getNameOfClass(type);
        }
        StringBuilder name = new StringBuilder(type.getSimpleName());
        for (Class<?> outer = type.getEnclosingClass(); outer != null; outer = outer.getEnclosingClass()) {
            name.insert(0, withoutLayerSuffix(outer.getSimpleName()));
        }
        return name.toString();
    }

    /** 서비스·컨트롤러 안에 둔 응답 타입은 계층 이름을 빼고 짓는다(PaymentReminderService.Result → PaymentReminderResult). */
    private static String withoutLayerSuffix(String name) {
        for (String suffix : List.of("Service", "Controller")) {
            if (name.endsWith(suffix) && name.length() > suffix.length()) {
                return name.substring(0, name.length() - suffix.length());
            }
        }
        return name;
    }

    /** 공용 변환기 목록의 기본 ModelResolver를 같은 설정의 이름 규칙 적용본으로 바꾼다. 여러 번 불러도 한 번만 바뀐다. */
    public static void install() {
        install(ModelConverters.getInstance(false));
        install(ModelConverters.getInstance(true));
    }

    private static void install(ModelConverters converters) {
        List<ModelConverter> current = new ArrayList<>(converters.getConverters());
        if (current.stream().noneMatch(converter -> converter.getClass() == ModelResolver.class)) {
            return;
        }
        current.forEach(converters::removeConverter);
        for (int index = current.size() - 1; index >= 0; index--) {
            ModelConverter converter = current.get(index);
            converters.addConverter(converter.getClass() == ModelResolver.class ? named((ModelResolver) converter) : converter);
        }
    }

    private static ModelResolver named(ModelResolver original) {
        ModelResolver named = new ModelResolver(original.objectMapper(), INSTANCE);
        for (String field : List.of("openapi31", "schemaResolution", "configuration")) {
            var declared = ReflectionUtils.findField(ModelResolver.class, field);
            if (declared != null) {
                ReflectionUtils.makeAccessible(declared);
                ReflectionUtils.setField(declared, named, ReflectionUtils.getField(declared, original));
            }
        }
        return named;
    }
}
