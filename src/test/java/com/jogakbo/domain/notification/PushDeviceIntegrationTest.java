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

import java.nio.charset.StandardCharsets;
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

        mvc.perform(request(access, "device-1", "IOS", "test-initial-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .doesNotContain("test-initial-token"));
        Long id = idOf("device-1");
        mvc.perform(request(access, "device-1", "IOS", "test-initial-token")).andExpect(status().isOk());
        mvc.perform(request(access, "device-1", "IOS", "test-rotated-token")).andExpect(status().isOk());

        assertThat(count()).isEqualTo(1);
        assertThat(idOf("device-1")).isEqualTo(id);
        assertThat(ownerOf("device-1")).isEqualTo(fan.getId());
        assertThat(jdbc.queryForObject("SELECT push_token FROM push_devices WHERE id = ?", String.class, id))
                .isEqualTo("test-rotated-token");
    }

    @Test
    void transfersTheTokenAndPreservesUnrelatedDevices() throws Exception {
        Member first = saveMember(MemberType.FAN);
        Member second = saveMember(MemberType.FAN);
        String firstAccess = bearer(first);
        String secondAccess = bearer(second);

        mvc.perform(request(firstAccess, "phone-a", "ANDROID", "test-transferred-token")).andExpect(status().isOk());
        mvc.perform(request(firstAccess, "tablet-a", "ANDROID", "test-unrelated-token")).andExpect(status().isOk());
        mvc.perform(request(secondAccess, "phone-b", "IOS", "test-replaced-token")).andExpect(status().isOk());

        mvc.perform(request(secondAccess, "phone-b", "IOS", "test-transferred-token")).andExpect(status().isOk());

        assertThat(count()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM push_devices WHERE device_id = ?", Integer.class,
                binary("phone-a"))).isZero();
        assertThat(ownerOf("phone-b")).isEqualTo(second.getId());
        assertThat(ownerOf("tablet-a")).isEqualTo(first.getId());

        mvc.perform(request(firstAccess, "phone-b", "IOS", "test-transferred-token")).andExpect(status().isOk());
        assertThat(ownerOf("phone-b")).isEqualTo(first.getId());

        mvc.perform(request(secondAccess, "browser-b", "WEB", "test-transferred-token")).andExpect(status().isOk());
        assertThat(count()).isEqualTo(2);
        assertThat(ownerOf("browser-b")).isEqualTo(second.getId());
    }

    @Test
    void concurrentRegistrationsKeepOneTokenOwner() throws Exception {
        Member first = saveMember(MemberType.FAN);
        Member second = saveMember(MemberType.FAN);
        var firstRequest = request(bearer(first), "device-1", "ANDROID", "test-contended-token");
        var secondRequest = request(bearer(second), "device-2", "IOS", "test-contended-token");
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
    void logoutClearsOnlyTheSessionThatStillOwnsTheRegisteredDevice() throws Exception {
        Member fan = saveMember(MemberType.FAN);
        var original = sessions.create(fan);
        var replacement = sessions.create(fan);
        var secondDevice = sessions.create(fan);
        mvc.perform(request("Bearer " + original.accessToken(), "shared-device", "IOS", "test-shared-token"))
                .andExpect(status().isOk());
        mvc.perform(request("Bearer " + replacement.accessToken(), "shared-device", "IOS", "test-shared-token"))
                .andExpect(status().isOk());
        mvc.perform(request("Bearer " + secondDevice.accessToken(), "second-device", "WEB", "test-second-token"))
                .andExpect(status().isOk());

        logout(original.refreshToken());
        assertThat(count()).isEqualTo(2);
        logout(replacement.refreshToken());
        assertThat(count()).isEqualTo(1);
        assertThat(ownerOf("second-device")).isEqualTo(fan.getId());
        mvc.perform(request("Bearer " + replacement.accessToken(), "shared-device", "IOS", "test-shared-token"))
                .andExpect(status().isUnauthorized());
        logout(secondDevice.refreshToken());
        assertThat(count()).isZero();
    }

    private void logout(String refreshToken) throws Exception {
        mvc.perform(post("/api/v1/auth/logout").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isOk());
    }

    @Test
    void requiresAnAuthenticatedFanAndValidDeviceData() throws Exception {
        String fan = bearer(saveMember(MemberType.FAN));
        String artist = bearer(saveMember(MemberType.ARTIST));
        mvc.perform(put(DEVICES)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        mvc.perform(request(artist, "device-1", "IOS", "test-fcm-token")).andExpect(status().isForbidden());
        mvc.perform(request(fan, "", "IOS", "test-fcm-token"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(request(fan, "device-1", "DESKTOP", "test-fcm-token")).andExpect(status().isBadRequest());
        mvc.perform(request(fan, "device-1", "IOS", "x".repeat(513))).andExpect(status().isBadRequest());
        mvc.perform(put(DEVICES).header("Authorization", fan).contentType("application/json").content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400_01"));
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + DEVICES + "'].put.responses['200']").exists());
        assertThat(count()).isZero();
    }

    private int executeWhenReady(MockHttpServletRequestBuilder request, CountDownLatch ready,
                                 CountDownLatch start) throws Exception {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Concurrent test did not start");
        }
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    private MockHttpServletRequestBuilder request(String access, String deviceId, String platform, String pushToken)
            throws Exception {
        return put(DEVICES).header("Authorization", access).contentType("application/json")
                .content(json.writeValueAsString(Map.of("deviceId", deviceId, "platform", platform,
                        "pushToken", pushToken)));
    }

    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM push_devices", Integer.class);
    }

    private Long idOf(String deviceId) {
        return jdbc.queryForObject("SELECT id FROM push_devices WHERE device_id = ?", Long.class, binary(deviceId));
    }

    private Long ownerOf(String deviceId) {
        return jdbc.queryForObject("SELECT member_id FROM push_devices WHERE device_id = ?", Long.class,
                binary(deviceId));
    }

    private byte[] binary(String deviceId) {
        return deviceId.getBytes(StandardCharsets.UTF_8);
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
