package com.jogakbo.global.config;

import com.jogakbo.domain.participation.controller.SandboxPaymentController;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import io.swagger.v3.oas.models.servers.Server;

import java.util.List;

@Configuration
@Conditional(SwaggerEnabledCondition.class)
public class SwaggerConfig {

    private static final String SECURITY_SCHEME_NAME = "Bearer Authentication";

    @Bean
    public OpenAPI jogakboOpenApi(Environment environment) {
        SecurityScheme securityScheme = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT");

        OpenAPI api = new OpenAPI()
                .info(new Info()
                        .title("JOGAKBO API")
                        .description("한국 문화 기반 굿즈 공동제작 플랫폼 JOGAKBO의 API 문서")
                        .version("v1"))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME))
                .components(new Components().addSecuritySchemes(SECURITY_SCHEME_NAME, securityScheme));
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            api.servers(List.of(new Server().url(environment.getRequiredProperty("app.swagger.server-url"))));
        }
        return api;
    }

    /** springdoc이 변환기를 등록한 뒤(모든 싱글톤 생성 후) 안쪽 타입 이름 규칙을 적용한다. */
    @Bean
    public SmartInitializingSingleton nestedSchemaNames() {
        return NestedSchemaNames::install;
    }

    @Bean
    public OpenApiCustomizer publicRouteSecurity() {
        return api -> {
            List.of("/api/v1/artists", "/api/v1/artists/{artistId}", "/api/v1/rankings/artists", "/api/v1/rankings/projects",
                    "/api/v1/artists/{artistId}/boats",
                    "/api/v1/projects", "/api/v1/projects/{projectId}", "/api/v1/projects/{projectId}/inquiries",
                    "/api/v1/surveys/{surveyId}", "/api/v1/artists/{artistId}/posts", "/api/v1/posts/{postId}",
                    "/api/v1/artists/{artistId}/reviews", "/api/v1/countries", "/api/v1/support/faqs").forEach(path -> {
                var item = api.getPaths().get(path);
                if (item != null) {
                    item.getGet().setSecurity(List.of(
                            new SecurityRequirement(),
                            new SecurityRequirement().addList(SECURITY_SCHEME_NAME)));
                }
            });
            List.of("/api/v1/payments/webhook/portone", SandboxPaymentController.PATH).forEach(path -> {
                var item = api.getPaths().get(path);
                if (item != null) {
                    item.getPost().setSecurity(List.of());
                }
            });
        };
    }
}
