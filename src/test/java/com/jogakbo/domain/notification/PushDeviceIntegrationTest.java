package com.jogakbo.domain.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=${PUSH_DEVICE_TEST_DB_URL:jdbc:h2:mem:push_device;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${PUSH_DEVICE_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${PUSH_DEVICE_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=${PUSH_DEVICE_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${PUSH_DEVICE_TEST_DDL_AUTO:create-drop}",
        "logging.level.org.hibernate.SQL=OFF"
})
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc
class PushDeviceIntegrationTest {
    private static final String DEVICES = "/api/v1/notifications/devices";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;

    @BeforeEach
    void clearDevices() {
        jdbc.update("DELETE FROM push_devices");
    }

    @Test
    void registersOneDeviceAndRotatesItsToken() throws Exception {
        Member fan = saveMember(MemberType.FAN);
        String access = bearer(fan);

        mvc.perform(request(access, "IOS", "test-initial-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .doesNotContain("test-initial-token"));
        Long id = idOf("test-initial-token");
        mvc.perform(request(access, "IOS", "test-initial-token")).andExpect(status().isOk());
        mvc.perform(request(access, "IOS", "test-rotated-token")).andExpect(status().isOk());

        assertThat(count()).isEqualTo(1);
        assertThat(idOf("test-rotated-token")).isEqualTo(id);
        assertThat(ownerOf("test-rotated-token")).isEqualTo(fan.getId());
        assertThat(jdbc.queryForObject("SELECT push_token FROM push_devices WHERE id = ?", String.class, id))
                .isEqualTo("test-rotated-token");
    }

    @Test
    void transfersTokenBetweenSessionsAndKeepsUnrelatedRegistration() throws Exception {
        Member first = saveMember(MemberType.FAN);
        Member second = saveMember(MemberType.FAN);
        String firstAccess = bearer(first);
        String secondAccess = bearer(second);
        mvc.perform(request(firstAccess, "ANDROID", "test-transferred-token")).andExpect(status().isOk());
        mvc.perform(request(secondAccess, "IOS", "test-replaced-token")).andExpect(status().isOk());
        Long secondId = idOf("test-replaced-token");
        mvc.perform(request(secondAccess, "IOS", "test-transferred-token")).andExpect(status().isOk());
        assertThat(count()).isEqualTo(1);
        assertThat(idOf("test-transferred-token")).isEqualTo(secondId);
        assertThat(ownerOf("test-transferred-token")).isEqualTo(second.getId());
        mvc.perform(request(firstAccess, "ANDROID", "test-other-token")).andExpect(status().isOk());
        mvc.perform(request(secondAccess, "WEB", "test-new-second-token")).andExpect(status().isOk());
        assertThat(count()).isEqualTo(2);
        assertThat(ownerOf("test-other-token")).isEqualTo(first.getId());
    }

    @Test
    void concurrentRegistrationsKeepOneTokenOwner() throws Exception {
        Member first = saveMember(MemberType.FAN);
        Member second = saveMember(MemberType.FAN);
        var firstRequest = request(bearer(first), "ANDROID", "test-contended-token");
        var secondRequest = request(bearer(second), "IOS", "test-contended-token");
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstResult = executor.submit(() -> executeWhenReady(firstRequest, ready, start));
            var secondResult = executor.submit(() -> executeWhenReady(secondRequest, ready, start));
            boolean bothReady = ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            assertThat(bothReady).isTrue();
            assertThat(firstResult.get(15, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(secondResult.get(15, TimeUnit.SECONDS)).isEqualTo(200);
        }
        assertThat(count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT member_id FROM push_devices", Long.class))
                .isIn(first.getId(), second.getId());
    }

    @Test
    void replacementLoginEndsTheOldSessionAndOldLogoutKeepsTheNewDevice() throws Exception {
        Member fan = saveMember(MemberType.FAN);
        var original = sessions.create(fan);
        mvc.perform(request("Bearer " + original.accessToken(), "IOS", "test-old-token"))
                .andExpect(status().isOk());

        var replacement = sessions.create(fan);
        assertThat(count()).isZero();
        mvc.perform(request("Bearer " + original.accessToken(), "IOS", "test-old-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(request("Bearer " + replacement.accessToken(), "IOS", "test-new-token"))
                .andExpect(status().isOk());

        logout(original.refreshToken());
        assertThat(count()).isEqualTo(1);
        assertThat(ownerOf("test-new-token")).isEqualTo(fan.getId());
        logout(replacement.refreshToken());
        assertThat(count()).isZero();
    }

    private void logout(String refreshToken) throws Exception {
        mvc.perform(post("/api/v1/auth/logout").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isOk());
    }

    @Test
    void requiresAnAuthenticatedUserAndValidDeviceData() throws Exception {
        String fan = bearer(saveMember(MemberType.FAN));
        Member administrator = saveMember(MemberType.FAN);
        ReflectionTestUtils.setField(administrator, "role", com.jogakbo.domain.member.entity.MemberRole.ADMIN);
        String admin = bearer(members.saveAndFlush(administrator));
        mvc.perform(put(DEVICES)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        mvc.perform(request(admin, "IOS", "test-fcm-token")).andExpect(status().isForbidden());
        mvc.perform(request(fan, "IOS", ""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(request(fan, "DESKTOP", "test-fcm-token")).andExpect(status().isBadRequest());
        mvc.perform(request(fan, "IOS", "x".repeat(513))).andExpect(status().isBadRequest());
        mvc.perform(put(DEVICES).header("Authorization", fan).contentType("application/json").content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400_01"));
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + DEVICES + "'].put.responses['200']").exists());
        assertThat(count()).isZero();
    }

    @Test
    void artistRegistersAndControlsOwnPreferencesWhileSuspendedArtistIsRejected() throws Exception {
        Member artist = saveMember(MemberType.ARTIST);
        String access = bearer(artist);
        mvc.perform(request(access, "ANDROID", "test-artist-device")).andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/notifications/settings")
                        .header("Authorization", access).contentType("application/json").content("{\"productionUpdateAlert\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.productionUpdateAlert").value(false));
        mvc.perform(get("/api/v1/notifications/settings").header("Authorization", access))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.productionUpdateAlert").value(false));
        ReflectionTestUtils.setField(artist, "status", com.jogakbo.domain.member.entity.MemberStatus.SUSPENDED);
        members.saveAndFlush(artist);
        mvc.perform(request(access, "ANDROID", "replacement-artist-device")).andExpect(status().is4xxClientError());
        assertThat(count()).isEqualTo(1);
    }

    private int executeWhenReady(MockHttpServletRequestBuilder request, CountDownLatch ready,
                                 CountDownLatch start) throws Exception {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent test did not start");
        }
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    private MockHttpServletRequestBuilder request(String access, String platform, String pushToken)
            throws Exception {
        return put(DEVICES).header("Authorization", access).contentType("application/json")
                .content(json.writeValueAsString(Map.of("platform", platform,
                        "pushToken", pushToken)));
    }

    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM push_devices", Integer.class);
    }

    private Long idOf(String token) {
        return jdbc.queryForObject("SELECT id FROM push_devices WHERE push_token = ?", Long.class, token);
    }

    private Long ownerOf(String token) {
        return jdbc.queryForObject("SELECT member_id FROM push_devices WHERE push_token = ?", Long.class, token);
    }

    private Member saveMember(MemberType type) {
        String name = UUID.randomUUID().toString().substring(0, 18);
        Member member = Member.createLocal(name + "@example.test", "unused-password-hash", name, "KR", "ko");
        member.configureSignup(type, null);
        ReflectionTestUtils.setField(member, "status", MemberStatus.ACTIVE);
        return members.saveAndFlush(member);
    }

    private String bearer(Member member) {
        return "Bearer " + sessions.create(member).accessToken();
    }
}
