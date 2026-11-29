package com.jogakbo.global.config;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:openapi-names;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "logging.level.org.hibernate.SQL=OFF"
})
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc
class OpenApiSchemaNameIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

    @Test
    void 서로_다른_응답_타입은_서로_다른_스키마_이름을_가진다() {
        Map<String, Set<String>> typesByName = new TreeMap<>();
        Set<String> visited = new HashSet<>();
        for (HandlerMethod handler : mappings.getHandlerMethods().values()) {
            if (!handler.getBeanType().getName().startsWith("com.jogakbo.")) continue;
            collect(mapper.constructType(handler.getReturnType().getGenericParameterType()), typesByName, visited);
            for (var parameter : handler.getMethodParameters()) {
                if (parameter.hasParameterAnnotation(RequestBody.class)) {
                    collect(mapper.constructType(parameter.getGenericParameterType()), typesByName, visited);
                }
            }
        }
        var duplicated = new TreeMap<String, Set<String>>();
        typesByName.forEach((name, types) -> { if (types.size() > 1) duplicated.put(name, types); });
        assertThat(typesByName).isNotEmpty();
        assertThat(duplicated).as("같은 스키마 이름으로 합쳐지는 타입").isEmpty();
    }

    @Test
    void 앱이_지적한_안쪽_타입이_각자_실제_필드로_문서화된다() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.NotificationListResponseItem.properties.notificationId").exists())
                .andExpect(jsonPath("$.components.schemas.TicketListItem.properties.participationId").exists())
                .andExpect(jsonPath("$.components.schemas.ReviewPageSummary.properties.totalCount").exists())
                .andExpect(jsonPath("$.components.schemas.ReviewPageItem.properties.content").exists())
                .andExpect(jsonPath("$.components.schemas.TicketDetailsDelivery.properties.trackingNumber").exists())
                .andExpect(jsonPath("$.components.schemas.CardCheckoutResult.properties.paymentStatus").exists())
                .andExpect(jsonPath("$.components.schemas.CardCheckoutResult.properties.paidAt").exists())
                .andExpect(jsonPath("$.components.schemas.TicketPaymentDetailsFailure.properties.failureCode").exists())
                .andExpect(jsonPath("$.components.schemas.BoardingQuoteShipping.properties.countryQuantity").exists())
                .andExpect(jsonPath("$.components.schemas.ProjectInquiryItemAnswer.properties.answeredAt").exists())
                .andExpect(jsonPath("$.components.schemas.PayoutAccountDestination.properties.bankAccount").exists())
                .andExpect(jsonPath("$.components.schemas.ProjectDetailResponseArtistSummary.properties.verified").exists())
                .andExpect(jsonPath("$.components.schemas.ProjectDetailResponseArtistSummary.properties.profileImageUrl").exists())
                .andExpect(jsonPath("$.components.schemas.ProjectDetailResponseArtistSummary.properties.following").exists())
                .andExpect(jsonPath("$.components.schemas.ProjectPriceTier.properties.fromQuantity").exists())
                .andExpect(jsonPath("$.components.schemas.SurveyPriceTier.properties.minQuantity").exists())
                .andExpect(jsonPath("$.components.schemas.Item").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.Result").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.Destination").doesNotExist());
    }

    @Test
    void 모든_API_성공_응답은_타입_있는_스키마를_제공한다() throws Exception {
        var document = mapper.readTree(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        var failures = new java.util.ArrayList<String>();
        document.path("paths").properties().forEach(path -> {
            if (!path.getKey().startsWith("/api/v1/")) return;
            path.getValue().properties().forEach(operation -> {
                var responses = operation.getValue().path("responses");
                boolean[] hasSuccess = {false};
                responses.properties().forEach(response -> {
                    if (!response.getKey().matches("2[0-9][0-9]")) return;
                    hasSuccess[0] = true;
                    // PortOne intentionally returns HTTP 200 without a body.
                    if (path.getKey().equals("/api/v1/payments/webhook/portone")) return;
                    var content = response.getValue().path("content");
                    // HTTP 204 must not declare a response body.
                    if (response.getKey().equals("204")) {
                        if (!content.isEmpty()) failures.add(path.getKey() + " " + operation.getKey() + ": 204에 content 있음");
                        return;
                    }
                    if (content.isEmpty()) failures.add(path.getKey() + " " + operation.getKey() + ": content 없음");
                    content.properties().forEach(media -> {
                        var schema = media.getValue().path("schema");
                        if (schema.isEmpty() || schema.toString().contains("MapStringObject"))
                            failures.add(path.getKey() + " " + operation.getKey() + ": " + schema);
                        String reference=schema.path("$ref").asText();
                        if(reference.startsWith("#/components/schemas/") && document.path("components").path("schemas")
                                .path(reference.substring("#/components/schemas/".length())).isMissingNode())
                            failures.add(path.getKey()+": 누락된 참조 "+reference);
                    });
                });
                if (!hasSuccess[0]) failures.add(path.getKey() + " " + operation.getKey() + ": 2xx 없음");
            });
        });
        assertThat(failures).isEmpty();
    }

    private void collect(JavaType type, Map<String, Set<String>> typesByName, Set<String> visited) {
        if (type == null || !visited.add(type.toCanonical())) return;
        if (HttpEntity.class.isAssignableFrom(type.getRawClass()) || type.isContainerType() || type.isReferenceType()) {
            if (type.getContentType() != null) collect(type.getContentType(), typesByName, visited);
            for (int index = 0; index < type.getBindings().size(); index++) {
                collect(type.getBindings().getBoundType(index), typesByName, visited);
            }
            return;
        }
        Class<?> raw = type.getRawClass();
        if (!raw.getName().startsWith("com.jogakbo.") || raw.isEnum()) return;
        typesByName.computeIfAbsent(NestedSchemaNames.INSTANCE.nameForType(type), key -> new TreeSet<>()).add(type.toCanonical());
        for (int index = 0; index < type.getBindings().size(); index++) {
            collect(type.getBindings().getBoundType(index), typesByName, visited);
        }
        var schema = raw.getAnnotation(io.swagger.v3.oas.annotations.media.Schema.class);
        if (schema != null) {
            for (Class<?> option : schema.oneOf()) collect(mapper.constructType(option), typesByName, visited);
        }
        if (raw.isSealed()) {
            for (Class<?> option : raw.getPermittedSubclasses()) collect(mapper.constructType(option), typesByName, visited);
        }
        for (BeanPropertyDefinition property : mapper.getSerializationConfig().introspect(type).findProperties()) {
            collect(property.getPrimaryType(), typesByName, visited);
        }
    }
}
