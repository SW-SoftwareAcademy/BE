package com.jogakbo.infrastructure.firebase;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.notification.service.PushSender;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;
class FcmConfigurationTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(FcmConfiguration.class)
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(RestClient.Builder.class, RestClient::builder);
    @Test void disabledFcmNeedsNeitherProjectNorCredentials() {
        context.withPropertyValues("app.fcm.enabled=false").run(app -> {
            assertThat(app).hasNotFailed(); assertThat(app).doesNotHaveBean(PushSender.class);
        });
    }
    @Test void enabledFcmRejectsMissingProjectBeforeCredentialLookup() {
        context.withPropertyValues("app.fcm.enabled=true", "app.fcm.project-id=").run(app -> {
            assertThat(app).hasFailed();
            assertThat(app.getStartupFailure()).hasRootCauseMessage("FCM_PROJECT_ID is required when FCM is enabled");
        });
    }
}
