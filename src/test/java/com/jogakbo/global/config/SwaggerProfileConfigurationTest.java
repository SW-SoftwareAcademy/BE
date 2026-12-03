package com.jogakbo.global.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class SwaggerProfileConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer());

    @Test
    void prodDefaultsToDisabledAndKeepsSchemaValidation() {
        runner.withPropertyValues("spring.profiles.active=prod").run(context -> {
            var env = context.getEnvironment();
            assertThat(env.getProperty("app.swagger.public-enabled", Boolean.class)).isFalse();
            assertThat(env.getProperty("springdoc.api-docs.enabled", Boolean.class)).isFalse();
            assertThat(env.getProperty("springdoc.swagger-ui.enabled", Boolean.class)).isFalse();
            assertThat(env.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
            assertThat(SwaggerEnabledCondition.enabled(env)).isFalse();
        });
    }

    @Test
    void oneEnvironmentSettingEnablesAllThreePartsInProdWithoutDev() {
        runner.withPropertyValues("spring.profiles.active=prod", "SWAGGER_PUBLIC_ENABLED=true").run(context -> {
            var env = context.getEnvironment();
            assertThat(env.getActiveProfiles()).containsExactly("prod");
            assertThat(env.getProperty("springdoc.api-docs.enabled", Boolean.class)).isTrue();
            assertThat(env.getProperty("springdoc.swagger-ui.enabled", Boolean.class)).isTrue();
            assertThat(env.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
            assertThat(SwaggerEnabledCondition.enabled(env)).isTrue();
        });
    }

    @Test
    void devRemainsEnabledEvenWhenThePublicFlagIsFalse() {
        runner.withPropertyValues("spring.profiles.active=dev", "SWAGGER_PUBLIC_ENABLED=false").run(context -> {
            var env = context.getEnvironment();
            assertThat(env.getProperty("springdoc.api-docs.enabled", Boolean.class)).isTrue();
            assertThat(env.getProperty("springdoc.swagger-ui.enabled", Boolean.class)).isTrue();
            assertThat(SwaggerEnabledCondition.enabled(env)).isTrue();
        });
    }
}
