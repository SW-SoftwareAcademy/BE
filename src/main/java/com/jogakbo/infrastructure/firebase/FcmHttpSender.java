package com.jogakbo.infrastructure.firebase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import com.jogakbo.domain.notification.service.PushSender;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

final class FcmHttpSender implements PushSender {
    private static final String FCM_ERROR_TYPE = "type.googleapis.com/google.firebase.fcm.v1.FcmError";

    private final RestClient client;
    private final ObjectMapper json;
    private final GoogleCredentials credentials;
    private final String projectId;

    FcmHttpSender(RestClient client, ObjectMapper json, GoogleCredentials credentials, String projectId) {
        this.client = client;
        this.json = json;
        this.credentials = credentials;
        this.projectId = projectId;
    }

    @Override
    public Result send(String registrationToken, Message message) {
        Map<String, String> display = new LinkedHashMap<>();
        display.put("title", message.title());
        if (message.body() != null) {
            display.put("body", message.body());
        }

        try {
            credentials.refreshIfExpired();
            return client.post()
                    .uri("/v1/projects/{projectId}/messages:send", projectId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(headers -> headers.setBearerAuth(credentials.getAccessToken().getTokenValue()))
                    .body(Map.of("message", Map.of("token", registrationToken,
                            "notification", display, "data", message.data())))
                    .exchange((request, response) -> {
                        if (response.getStatusCode().is2xxSuccessful()) {
                            return Result.SENT;
                        }
                        if (response.getStatusCode().value() == 404
                                && isUnregistered(json.readTree(response.getBody()))) {
                            return Result.UNREGISTERED;
                        }
                        return Result.FAILED;
                    });
        } catch (IOException | RestClientException exception) {
            return Result.FAILED;
        }
    }

    private boolean isUnregistered(JsonNode response) {
        if (response == null) {
            return false;
        }
        for (JsonNode detail : response.path("error").path("details")) {
            if (FCM_ERROR_TYPE.equals(detail.path("@type").asText())
                    && "UNREGISTERED".equals(detail.path("errorCode").asText())) {
                return true;
            }
        }
        return false;
    }
}
