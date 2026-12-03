package com.jogakbo.domain.translation.service;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.jogakbo.domain.common.service.QueryLanguage;
import com.jogakbo.domain.translation.dto.LocalizedView;
import com.jogakbo.domain.translation.dto.TranslationView;
import com.jogakbo.global.common.BaseResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import java.lang.reflect.RecordComponent;
import java.util.*;

/** Enrich only explicitly annotated DTOs AFTER the original service's visibility/ownership checks.
 * Traverses the complete page before one batched translation read; never loads hidden source fields.
 */
@RestControllerAdvice @RequiredArgsConstructor
public class TranslationResponseAdvice implements ResponseBodyAdvice<Object> {
    private final ObjectMapper json;
    private final QueryLanguage languages;
    private final TranslationQuery translations;
    public boolean supports(MethodParameter method,Class<? extends HttpMessageConverter<?>> converter) {
        return BaseResponse.class.isAssignableFrom(method.getParameterType());
    }
    record View(ObjectNode node,TranslationSource source) {}
    record Template(ObjectNode node,LocalizedView value) {}
    public Object beforeBodyWrite(Object body,MethodParameter method,MediaType media,
            Class<? extends HttpMessageConverter<?>> converter,ServerHttpRequest request,ServerHttpResponse response) {
        if(!(body instanceof BaseResponse<?> base) || !base.success() || request.getMethod()!=HttpMethod.GET) return body;
        String path=request.getURI().getPath();
        if(!path.startsWith("/api/v1/") || path.startsWith("/api/v1/admin/")) return body;
        JsonNode tree=json.valueToTree(body); List<View> views=new ArrayList<>(); List<Template> templates=new ArrayList<>();
        collect(body,tree,views,templates);
        if(views.isEmpty() && templates.isEmpty()) return body;
        var auth=SecurityContextHolder.getContext().getAuthentication();
        Long memberId=auth!=null && auth.getPrincipal() instanceof Long id?id:null;
        String lang=request instanceof ServletServerHttpRequest servlet?servlet.getServletRequest().getParameter("lang"):null;
        String language=languages.resolve(lang,memberId);
        templates.forEach(t->t.value().localize(t.node(),language));
        if(views.isEmpty()) return tree;
        var blocks=translations.read(views.stream().map(View::source).toList(),language);
        for(int i=0;i<views.size();i++) { if(blocks.get(i)!=null) views.get(i).node().set("translation",json.valueToTree(blocks.get(i))); }
        return tree;
    }
    private void collect(Object value,JsonNode node,List<View> views,List<Template> templates) {
        if(value==null || node==null || node.isNull()) return;
        if(value instanceof Iterable<?> iterable) {
            int i=0; for(Object child:iterable) collect(child,node.path(i++),views,templates); return;
        }
        if(!value.getClass().isRecord()) return;
        if(value instanceof LocalizedView localized && node instanceof ObjectNode object) templates.add(new Template(object,localized));
        var annotation=value.getClass().getAnnotation(TranslationView.class);
        if(annotation!=null && node.isObject() && !"TAKEN_DOWN".equals(node.path("status").asText())) {
            String type=annotation.type(), idField=annotation.id();
            if(type.equals("PROJECT_SURVEY")) {
                type="SURVEY".equals(node.path("type").asText())?"SURVEY":"PROJECT";
                idField=idField.equals("id")?"id":type.equals("SURVEY")?"surveyId":"projectId";
            }
            long id=node.path(idField).asLong(); Map<String,String> fields=new TreeMap<>();
            for(String mapping:annotation.fields()) {
                String[] parts=mapping.split("=",2); String path=parts[parts.length-1];
                int each=path.indexOf(".*.");
                if(each<0) { put(fields,parts[0],at(node,path)); continue; }
                String list=path.substring(0,each), item=path.substring(each+3); JsonNode array=at(node,list);
                for(int i=0;i<array.size();i++) put(fields,list+"."+i+"."+item,at(array.path(i),item));
            }
            if(id>0 && !fields.isEmpty()) views.add(new View((ObjectNode)node,new TranslationSource(type,id,fields)));
        }
        for(RecordComponent component:value.getClass().getRecordComponents()) {
            // @JsonUnwrapped puts the component's properties directly on this node.
            JsonNode child=component.getAccessor().isAnnotationPresent(JsonUnwrapped.class)?node:node.path(component.getName());
            try { collect(component.getAccessor().invoke(value),child,views,templates); }
            catch(ReflectiveOperationException e) { throw new IllegalStateException("Translation response traversal failed",e); }
        }
    }
    private static JsonNode at(JsonNode node,String path) {
        for(String segment:path.split("\\.")) node=node.path(segment);
        return node;
    }
    private static void put(Map<String,String> fields,String name,JsonNode text) {
        if(text.isTextual() && !text.asText().isBlank()) fields.put(name,text.asText());
    }
}
