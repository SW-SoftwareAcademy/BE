package com.jogakbo.domain.translation.service;

import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.util.*;

@Configuration
public class TranslationOpenApi {
    @Bean
    public OpenApiCustomizer translationLanguageParameter() {
        return api -> {
            if(api.getPaths()==null || api.getComponents()==null) return;
            var definitions=api.getComponents().getSchemas();
            api.getPaths().forEach((path,item)->{
                var get=item.getGet();
                if(get==null || path.startsWith("/api/v1/admin/") || get.getResponses()==null) return;
                boolean translated=get.getResponses().values().stream().filter(r->r.getContent()!=null)
                        .flatMap(r->r.getContent().values().stream())
                        .anyMatch(media->containsTranslation(media.getSchema(),definitions,new HashSet<>()));
                if(translated && (get.getParameters()==null || get.getParameters().stream().noneMatch(p->"lang".equals(p.getName())))) {
                    get.addParametersItem(new Parameter().name("lang").in("query").required(false)
                            .description("기계 번역 표시 언어. lang → 회원 저장 언어 → ko. fil은 기존 허용값이며 번역은 en. 기존 원문 필드가 기준입니다.")
                            .schema(new StringSchema()._enum(List.of("ko","en","ja","fil"))));
                }
            });
        };
    }
    private boolean containsTranslation(Schema<?> schema,Map<String,Schema> definitions,Set<String> visited) {
        if(schema==null) return false;
        if(schema.get$ref()!=null) {
            String name=schema.get$ref().substring(schema.get$ref().lastIndexOf('/')+1);
            return visited.add(name) && containsTranslation(definitions.get(name),definitions,visited);
        }
        if(schema.getProperties()!=null) {
            if(schema.getProperties().containsKey("translation")) return true;
            for(var child:schema.getProperties().values()) if(containsTranslation(child,definitions,visited)) return true;
        }
        if(containsTranslation(schema.getItems(),definitions,visited)) return true;
        for(var variants:List.of(Optional.ofNullable(schema.getOneOf()).orElse(List.of()),
                Optional.ofNullable(schema.getAllOf()).orElse(List.of()),Optional.ofNullable(schema.getAnyOf()).orElse(List.of())))
            for(var child:variants) if(containsTranslation(child,definitions,visited)) return true;
        return false;
    }
}
