package com.jogakbo.domain.notification;

import com.jogakbo.domain.artist.entity.ArtistFollow;
import com.jogakbo.domain.artist.repository.ArtistFollowRepository;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.notification.entity.Notification.Type;
import com.jogakbo.domain.notification.repository.NotificationRepository;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import com.jogakbo.domain.notification.service.NotificationPublisher.Notice;
import com.jogakbo.domain.notification.service.NotificationPublisher.PushPreference;
import com.jogakbo.domain.notification.service.NotificationPublisher.Text;
import com.jogakbo.domain.notification.service.PushSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static com.jogakbo.domain.notification.entity.Notification.TargetType.PROJECT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(properties = {
        "spring.datasource.url=${NOTIFICATION_TEST_DB_URL:jdbc:h2:mem:notification_push;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${NOTIFICATION_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${NOTIFICATION_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=${NOTIFICATION_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${NOTIFICATION_TEST_DDL_AUTO:create-drop}",
        "logging.level.org.hibernate.SQL=OFF"
})
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc
class NotificationPushIntegrationTest {
    private static final String INBOX = "/api/v1/notifications";
    private static final Notice PAYMENT = new Notice(Type.PAYMENT_REQUEST, null, null, PushPreference.PAYMENT, null);

    @Autowired MockMvc mvc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;
    @Autowired ArtistFollowRepository follows;
    @Autowired NotificationPublisher publisher;
    @Autowired NotificationRepository notifications;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoBean PushSender sender;
    @MockitoBean(name = "notificationPushExecutor") TaskExecutor executor;

    @BeforeEach
    void runQueuedPushesOnAWorker() {
        doAnswer(invocation -> {
            CompletableFuture.runAsync(invocation.getArgument(0, Runnable.class)).join();
            return null;
        }).when(executor).execute(any(Runnable.class));
    }

    @Test
    void sendsTheStoredLocalizedContentToTheRecipientsDevicesAndRemovesOnlyTheInvalidToken() throws Exception {
        Member fan = saveFan("ja");
        String access = bearer(fan);
        register(access, "valid");
        register(bearer(saveFan("ko")), "other");
        when(sender.send(eq("push-valid"), any())).thenReturn(PushSender.Result.SENT);

        Long id = publisher.publish(fan.getId(), PAYMENT, language -> {
            assertThat(language).isEqualTo("ja");
            return new Text("支払いの案内", "共同制作");
        });

        var sent = ArgumentCaptor.forClass(PushSender.Message.class);
        verify(sender).send(eq("push-valid"), sent.capture());
        assertThat(sent.getValue().title()).isEqualTo(notifications.findById(id).orElseThrow().getTitle());
        assertThat(sent.getValue().body()).isEqualTo("共同制作");
        assertThat(sent.getValue().data()).containsAllEntriesOf(
                Map.of("notificationId", id.toString(), "type", "PAYMENT_REQUEST"));
        verifyNoMoreInteractions(sender);
        assertThat(tokenCount("valid")).isEqualTo(1);
        assertThat(tokenCount("other")).isEqualTo(1);

        when(sender.send(eq("push-valid"), any())).thenReturn(PushSender.Result.FAILED);
        publisher.publish(fan.getId(), PAYMENT, language -> new Text("결제", null));
        assertThat(tokenCount("valid")).isEqualTo(1);
        when(sender.send(eq("push-valid"), any())).thenReturn(PushSender.Result.UNREGISTERED);
        publisher.publish(fan.getId(), PAYMENT, language -> new Text("결제", null));
        assertThat(tokenCount("valid")).isZero();
        assertThat(tokenCount("other")).isEqualTo(1);
    }

    @ParameterizedTest(name = "registration with a changed {0} is kept")
    @ValueSource(strings = {"token", "session"})
    void preservesARegistrationChangedWhileSending(String changedField) throws Exception {
        Member fan = saveFan("ko");
        String access = bearer(fan);
        boolean rotatesToken = "token".equals(changedField);
        String token = "push-changing-" + changedField;
        String newToken = rotatesToken ? "push-rotated-token" : token;
        registerToken(access, token);
        Long registeredId = jdbc.queryForObject("SELECT id FROM push_devices WHERE push_token = ?", Long.class, token);
        String originalSession = jdbc.queryForObject(
                "SELECT session_id FROM push_devices WHERE id = ?", String.class, registeredId);
        AtomicReference<Boolean> transactionAtSend = new AtomicReference<>();
        when(sender.send(eq(token), any())).thenAnswer(invocation -> {
            boolean active = TransactionSynchronizationManager.isActualTransactionActive();
            transactionAtSend.set(active);
            if (!active) {
                registerToken(rotatesToken ? access : bearer(fan), newToken);
            }
            return PushSender.Result.UNREGISTERED;
        });

        publisher.publish(fan.getId(), PAYMENT, language -> new Text("결제", null));

        assertThat(transactionAtSend).hasValue(false);
        Long currentRegistration = jdbc.queryForObject("SELECT id FROM push_devices WHERE push_token = ?", Long.class, newToken);
        String currentSession = jdbc.queryForObject(
                "SELECT session_id FROM push_devices WHERE id = ?", String.class, currentRegistration);
        if (rotatesToken) {
            assertThat(currentRegistration).isEqualTo(registeredId);
            assertThat(currentSession).isEqualTo(originalSession);
        } else {
            assertThat(currentSession).isNotEqualTo(originalSession);
        }
    }

    @Test
    void respectsGlobalSettingsAndTheCurrentArtistFollowSettings() throws Exception {
        Member fan = saveFan("ko");
        String access = bearer(fan);
        register(access, "preferences");
        long artistId = saveArtist();
        ArtistFollow follow = ArtistFollow.create(fan.getId(), artistId);
        follow.updateNotifications(false, true);
        follows.save(follow);
        set(access, "{\"paymentAlert\":false}");
        when(sender.send(anyString(), any())).thenReturn(PushSender.Result.SENT);
        var newProject = new Notice(Type.NEW_PROJECT, PROJECT, 10L, PushPreference.NEW_PROJECT, artistId);
        var update = new Notice(Type.ARTIST_UPDATE, PROJECT, 10L, PushPreference.PRODUCTION_UPDATE, artistId);

        Long mutedPayment = publisher.publish(fan.getId(), PAYMENT, language -> new Text("결제", null));
        publisher.publish(fan.getId(), newProject, language -> new Text("새 배", null));
        verifyNoInteractions(sender);
        mvc.perform(get("/api/v1/notifications").header("Authorization", access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.notificationId == " + mutedPayment + ")].type")
                        .value(org.hamcrest.Matchers.contains("PAYMENT_REQUEST")));
        set(access, "{\"productionUpdateAlert\":false}");
        publisher.publish(fan.getId(), update, language -> new Text("제작", null));
        verifyNoInteractions(sender);
        Long departure = publisher.publish(fan.getId(), new Notice(Type.PROJECT_DEPARTED,
                com.jogakbo.domain.notification.entity.Notification.TargetType.PARTICIPATION, 10L,
                PushPreference.PARTICIPANT_UPDATE, null), language -> new Text("출항", null));
        assertThat(notifications.existsById(departure)).isTrue();
        verifyNoInteractions(sender);

        set(access, "{\"productionUpdateAlert\":true}");
        var id = publisher.publish(fan.getId(), update, language -> new Text("제작", null));
        var sent = ArgumentCaptor.forClass(PushSender.Message.class);
        verify(sender).send(eq("push-preferences"), sent.capture());
        assertThat(sent.getValue().data()).containsEntry("notificationId", id.toString())
                .containsEntry("targetType", "PROJECT").containsEntry("targetId", "10");
    }

    @Test
    void skipsRolledBackNotificationsAndDevicesThatHaveNotRegisteredWithASession() throws Exception {
        Member fan = saveFan("ko");
        String access = bearer(fan);
        register(access, "old-session");
        var transaction = new TransactionTemplate(transactionManager);

        Long rolledBack = transaction.execute(status -> {
            Long id = publisher.publish(fan.getId(), PAYMENT, language -> new Text("취소될 알림", null));
            status.setRollbackOnly();
            return id;
        });
        assertThat(notifications.existsById(rolledBack)).isFalse();
        verifyNoInteractions(sender);

        jdbc.update("UPDATE push_devices SET session_id = NULL WHERE member_id = ?", fan.getId());
        assertThat(notifications.existsById(
                publisher.publish(fan.getId(), PAYMENT, language -> new Text("보관한 알림", null)))).isTrue();
        verifyNoInteractions(sender);
    }

    @Test
    void retainsTheInboxRecordIfThePushQueueCannotAcceptTheTask() {
        Member fan = saveFan("ko");
        doThrow(new TaskRejectedException("simulated full queue")).when(executor).execute(any(Runnable.class));

        Long id = publisher.publish(fan.getId(), PAYMENT, language -> new Text("결제", null));

        assertThat(notifications.existsById(id)).isTrue();
        verifyNoInteractions(sender);
    }

    private void register(String access, String name) throws Exception {
        registerToken(access, "push-" + name);
    }

    private void registerToken(String access, String token) throws Exception {
        mvc.perform(put(INBOX + "/devices").header("Authorization", access).contentType("application/json")
                        .content("""
                                {"platform":"ANDROID","pushToken":"%s"}
                                """.formatted(token)))
                .andExpect(status().isOk());
    }

    private void set(String access, String body) throws Exception {
        mvc.perform(patch(INBOX + "/settings").header("Authorization", access).contentType("application/json")
                        .content(body))
                .andExpect(status().isOk());
    }

    private int tokenCount(String token) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM push_devices WHERE push_token = ?", Integer.class,
                "push-" + token);
    }

    private String bearer(Member fan) {
        return "Bearer " + sessions.create(fan).accessToken();
    }

    private Member saveFan(String language) {
        String name = UUID.randomUUID().toString().substring(0, 18);
        return members.saveAndFlush(Member.createLocal(name + "@example.test", "unused-password-hash", name,
                "KR", language));
    }

    private long saveArtist() {
        String name = UUID.randomUUID().toString().substring(0, 18);
        Member member = Member.createLocal(name + "@example.test", "unused-password-hash", name, "KR", "ko");
        member.configureSignup(MemberType.ARTIST, null);
        ReflectionTestUtils.setField(member, "artistStatus", ArtistStatus.APPROVED);
        members.saveAndFlush(member);
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("""
                INSERT INTO artists (member_id, artist_name, follower_count, is_verified, created_at, updated_at)
                VALUES (?, ?, 0, true, ?, ?)
                """, member.getId(), name, now, now);
        return jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, member.getId());
    }
}
