package com.jogakbo.global.config;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:swagger_prod_off;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt.secret=swagger-test-secret-at-least-thirty-two-characters",
        "SWAGGER_PUBLIC_ENABLED=false", "management.health.mail.enabled=false"
})
@ActiveProfiles("prod")
@AutoConfigureMockMvc
class ProdSwaggerDisabledIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ApplicationContext context;

    @Test
    void disabledDocsStayProtectedAndTheirEndpointsAreNotRegistered() throws Exception {
        for (String path : List.of("/swagger-ui.html", "/swagger-ui/index.html", "/v3/api-docs", "/v3/api-docs/swagger-config")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        }
        var mappings = context.getBean("requestMappingHandlerMapping",
                org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping.class);
        assertThat(mappings.getHandlerMethods().keySet())
                .noneMatch(mapping -> mapping.getPatternValues().contains("/v3/api-docs"));
        assertThat(context.getBeansOfType(OpenAPI.class)).isEmpty();
        mvc.perform(get("/api/v1/members/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
