package com.jogakbo.global.config;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** Keep documentation metadata and anonymous access on the same profile/flag policy. */
public class SwaggerEnabledCondition implements Condition {
    public static boolean enabled(Environment environment) {
        return environment.acceptsProfiles(Profiles.of("dev"))
                || (environment.acceptsProfiles(Profiles.of("prod"))
                && environment.getProperty("app.swagger.public-enabled", Boolean.class, false));
    }

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        return enabled(context.getEnvironment());
    }
}
