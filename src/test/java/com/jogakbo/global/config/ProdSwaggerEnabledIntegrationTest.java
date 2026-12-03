package com.jogakbo.global.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Only the test's isolated in-memory fixture overrides DDL; production YAML stays validate.
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:swagger_prod_on;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt.secret=swagger-test-secret-at-least-thirty-two-characters",
        "SWAGGER_PUBLIC_ENABLED=true", "management.health.mail.enabled=false"
})
@ActiveProfiles("prod")
@AutoConfigureMockMvc
class ProdSwaggerEnabledIntegrationTest {
    @Autowired MockMvc mvc;

    @Test
    void servesUiAssetsAndAuthenticatedApiDocumentationAtTheProductionOrigin() throws Exception {
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/swagger-ui/swagger-ui.css")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs").header("Host", "localhost:8080"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.servers[0].url").value("https://api.timeto.asia"))
                .andExpect(jsonPath("$.components.securitySchemes['Bearer Authentication'].scheme").value("bearer"))
                .andExpect(jsonPath("$.components.schemas.TicketListItem.properties.boardedAt").exists());
    }

    @Test
    void allOtherAuthenticationRulesAndNearbyPathsRemainProtected() throws Exception {
        for (String path : List.of("/api/v1/members/me", "/api/v1/notifications", "/api/v1/admin/members",
                "/swagger-ui-private", "/v3/api-docs-private", "/swagger-ui.html/other")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        }
        mvc.perform(get("/api/v1/admin/members").with(user("fixture").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
