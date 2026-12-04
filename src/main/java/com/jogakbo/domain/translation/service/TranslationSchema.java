package com.jogakbo.domain.translation.service;

import com.jogakbo.domain.translation.dto.*;
import com.fasterxml.jackson.databind.JavaType;
import io.swagger.v3.core.converter.*;
import io.swagger.v3.oas.models.media.Schema;
import org.springframework.stereotype.Component;
import java.util.Iterator;

@Component
public class TranslationSchema implements ModelConverter {
    @Override public Schema resolve(AnnotatedType type,ModelConverterContext context,Iterator<ModelConverter> chain) {
        Schema schema=chain.hasNext()?chain.next().resolve(type,context,chain):null;
        Class<?> raw=type.getType() instanceof JavaType java?java.getRawClass():type.getType() instanceof Class<?> c?c:null;
        if(schema!=null && raw!=null && raw.getAnnotationsByType(TranslationView.class).length>0) {
            Schema target=schema.get$ref()==null?schema:context.getDefinedModels().get(schema.get$ref().substring(schema.get$ref().lastIndexOf('/')+1));
            if(target!=null) target.addProperty("translation",context.resolve(new AnnotatedType(TranslationBlock.class).resolveAsRef(true)));
        }
        return schema;
    }
}
