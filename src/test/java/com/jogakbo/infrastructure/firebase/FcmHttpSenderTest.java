package com.jogakbo.infrastructure.firebase;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.jogakbo.domain.notification.service.PushSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class FcmHttpSenderTest {
    private static final String URL = "https://fcm.googleapis.com/v1/projects/test-project/messages:send";
    private static final PushSender.Message MESSAGE = new PushSender.Message("알림 제목", "알림 본문",
            Map.of("notificationId", "1", "type", "NEW_PROJECT"));

    private GoogleCredentials credentials;
    private MockRestServiceServer server;
    private FcmHttpSender sender;

    @BeforeEach
    void prepare() {
        var builder = RestClient.builder().baseUrl("https://fcm.googleapis.com");
        server = MockRestServiceServer.bindTo(builder).build();
        credentials = mock(GoogleCredentials.class);
        when(credentials.getAccessToken()).thenReturn(
                new AccessToken("test-access-token", Date.from(Instant.now().plusSeconds(60))));
        sender = new FcmHttpSender(builder.build(), new ObjectMapper(), credentials, "test-project");
    }

    @Test
    void sendsAuthorizedHttpV1RequestWithTheStoredContent() {
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-access-token"))
                .andExpect(jsonPath("$.message.token").value("test-fcm-token"))
                .andExpect(jsonPath("$.message.notification.title").value("알림 제목"))
                .andExpect(jsonPath("$.message.notification.body").value("알림 본문"))
                .andExpect(jsonPath("$.message.data.notificationId").value("1"))
                .andRespond(withSuccess("{\"name\":\"projects/test-project/messages/1\"}", MediaType.APPLICATION_JSON));

        assertThat(sender.send("test-fcm-token", MESSAGE)).isEqualTo(PushSender.Result.SENT);
        server.verify();
    }

    @Test
    void onlyExplicitUnregisteredResponseAllowsRemovingTheDevice() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON).body("""
                        {"error":{"details":[{"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError",
                          "errorCode":"UNREGISTERED"}]}}
                        """));
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\":{\"status\":\"NOT_FOUND\"}}"));
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON).body("""
                        {"error":{"details":[{"@type":"type.googleapis.com/google.firebase.fcm.v1.FcmError",
                          "errorCode":"INVALID_ARGUMENT"}]}}
                        """));

        assertThat(sender.send("test-fcm-token", MESSAGE)).isEqualTo(PushSender.Result.UNREGISTERED);
        assertThat(sender.send("test-fcm-token", MESSAGE)).isEqualTo(PushSender.Result.FAILED);
        assertThat(sender.send("test-fcm-token", MESSAGE)).isEqualTo(PushSender.Result.FAILED);
        assertThat(sender.send("test-fcm-token", MESSAGE)).isEqualTo(PushSender.Result.FAILED);
        server.verify();
    }

    @Test
    void keepsRegistrationOnCredentialFailureWithoutMakingAnFcmRequest() throws IOException {
        doThrow(new IOException("simulated credential failure")).when(credentials).refreshIfExpired();

        assertThat(sender.send("test-fcm-token", MESSAGE)).isEqualTo(PushSender.Result.FAILED);
        server.verify();
    }
}
