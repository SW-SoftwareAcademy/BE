package com.jogakbo.infrastructure.firebase;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import com.jogakbo.domain.notification.service.PushSender;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.fcm.enabled", havingValue = "true")
class FcmConfiguration {
    @Bean
    PushSender fcmPushSender(RestClient.Builder builder, ObjectMapper json,
                             @Value("${app.fcm.project-id}") String projectId) throws IOException {
        if (projectId.isBlank()) {
            throw new IllegalStateException("FCM_PROJECT_ID is required when FCM is enabled");
        }
        var credentials = GoogleCredentials.getApplicationDefault()
                .createScoped("https://www.googleapis.com/auth/firebase.messaging");
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        var client = builder.baseUrl("https://fcm.googleapis.com").requestFactory(factory).build();
        return new FcmHttpSender(client, json, credentials, projectId);
    }
}
