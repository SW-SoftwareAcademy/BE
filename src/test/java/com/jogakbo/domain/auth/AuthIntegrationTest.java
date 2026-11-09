package com.jogakbo.domain.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.auth.google.GoogleTokenVerifier;
import com.jogakbo.domain.auth.mail.EmailVerificationSender;
import com.jogakbo.domain.auth.repository.AuthSessionRepository;
import com.jogakbo.domain.auth.repository.RefreshTokenRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:auth;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt.secret=test-jwt-secret-key-with-at-least-32-characters"
        , "app.rejoin.hmac-secret=test-rejoin-secret-with-at-least-32-characters"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@org.springframework.context.annotation.Import(AuthIntegrationTest.ProtectedEndpoint.class)
class AuthIntegrationTest {
    @org.springframework.web.bind.annotation.RestController
    static class ProtectedEndpoint {
        @org.springframework.web.bind.annotation.GetMapping("/protected")
        String get() { return "ok"; }
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MemberRepository members;
    @Autowired AuthSessionRepository sessions;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired PasswordEncoder passwords;
    @Autowired com.jogakbo.domain.auth.repository.PublishedTermsRepository terms;
    @Autowired com.jogakbo.domain.auth.repository.MemberAgreementRepository agreements;
    @Autowired com.jogakbo.domain.auth.repository.RejoinRestrictionRepository restrictions;
    @Autowired com.jogakbo.domain.auth.service.RejoinRestrictionService rejoin;
    @MockitoBean GoogleTokenVerifier google;
    @MockitoBean EmailVerificationSender mail;

    @BeforeEach
    void prepare() {
        refreshTokens.deleteAll();
        sessions.deleteAll();
        members.deleteAll();
        agreements.deleteAll();
        terms.deleteAll();
        restrictions.deleteAll();
        members.save(Member.createLocal("user@example.com", passwords.encode("password1"), "조각보", "KR", "ko"));
    }

    void publishTerms() {
        for (String id : java.util.List.of("SERVICE_TERMS", "PRIVACY", "AGE_OVER14", "MARKETING")) {
            terms.save(com.jogakbo.domain.auth.entity.PublishedTerms.publish(id, "test-version", "테스트용 " + id,
                    !id.equals("MARKETING"), id.equals("SERVICE_TERMS") || id.equals("PRIVACY"), "테스트 전용 약관 본문"));
        }
    }

    @Test
    void availabilityNormalizesNamesAndHonorsTypeAndRejoinRestriction() throws Exception {
        mvc.perform(get("/api/v1/auth/check-email").param("email", " USER@Example.com "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(false))
                .andExpect(jsonPath("$.data.email").value("user@example.com"));
        mvc.perform(get("/api/v1/auth/check-nickname").param("nickname", " 조각보 "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(false));
        mvc.perform(get("/api/v1/auth/check-artist-name").param("artistName", "조각보"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(true));
        mvc.perform(get("/api/v1/auth/check-nickname").param("nickname", "공백 불가"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get("/api/v1/auth/check-nickname"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get("/api/v1/auth/check-email").param("email", "invalid"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        rejoin.restrictAfterWithdrawal("New@Example.com", "old-subject", LocalDateTime.now());
        mvc.perform(get("/api/v1/auth/check-email").param("email", "new@example.com"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(false));
        assertThat(restrictions.findAll()).noneMatch(r -> r.getFingerprint().contains("example"));
        rejoin.restrictAfterWithdrawal("expired@example.com", null, LocalDateTime.now().minusDays(7));
        mvc.perform(get("/api/v1/auth/check-email").param("email", "expired@example.com"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(true));
    }

    @Test
    void termsRequireRealPublishedDataAndReturnFourItems() throws Exception {
        mvc.perform(get("/api/v1/auth/terms")).andExpect(status().isInternalServerError());
        publishTerms();
        mvc.perform(get("/api/v1/auth/terms")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.terms.length()").value(4))
                .andExpect(jsonPath("$.data.terms[0].termsId").value("SERVICE_TERMS"))
                .andExpect(jsonPath("$.data.terms[3].required").value(false))
                .andExpect(jsonPath("$.data.terms[3].content").isEmpty());
    }

    JsonNode postJson(String path, Object body, int status) throws Exception {
        String result = mvc.perform(post("/api/v1/auth" + path).contentType("application/json")
                        .content(json.writeValueAsString(body)))
                .andExpect(status().is(status)).andReturn().getResponse().getContentAsString();
        return json.readTree(result).path("data");
    }

    JsonNode login() throws Exception {
        return postJson("/login", Map.of("email", " User@Example.com ", "password", "password1"), 200);
    }

    @Test
    void rotationReplayRevokesOnlyThatDeviceAndLogoutIsIdempotent() throws Exception {
        JsonNode first = login();
        JsonNode otherDevice = login();
        String refresh = first.path("refreshToken").asText();
        JsonNode rotated = postJson("/tokens/refresh", Map.of("refreshToken", refresh), 200);
        assertThat(rotated.path("refreshToken").asText()).isNotEqualTo(refresh);
        assertThat(rotated.path("expiresInSeconds").asLong()).isEqualTo(1800);
        assertThat(rotated.path("refreshExpiresInSeconds").asLong()).isEqualTo(1209600);
        assertThat(refreshTokens.findAll()).noneMatch(token -> token.getTokenHash().equals(refresh));
        mvc.perform(get("/protected").header("Authorization", "Bearer " + first.path("accessToken").asText()))
                .andExpect(status().isOk());
        postJson("/tokens/refresh", Map.of("refreshToken", refresh), 401);
        mvc.perform(get("/protected").header("Authorization", "Bearer " + rotated.path("accessToken").asText()))
                .andExpect(status().isUnauthorized());
        postJson("/tokens/refresh", Map.of("refreshToken", rotated.path("refreshToken").asText()), 401);
        mvc.perform(get("/protected").header("Authorization", "Bearer " + otherDevice.path("accessToken").asText()))
                .andExpect(status().isOk());
        postJson("/logout", Map.of("refreshToken", otherDevice.path("refreshToken").asText()), 200);
        postJson("/logout", Map.of("refreshToken", otherDevice.path("refreshToken").asText()), 200);
        postJson("/logout", Map.of("refreshToken", "unknown"), 200);
        mvc.perform(get("/protected").header("Authorization", "Bearer " + otherDevice.path("accessToken").asText()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void fifthFailureLocksPersistentlyAndExpiryResetsFailures() throws Exception {
        for (int count = 0; count < 4; count++) {
            postJson("/login", Map.of("email", "user@example.com", "password", "wrong"), 401);
        }
        mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content("{\"email\":\"user@example.com\",\"password\":\"wrong\"}"))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "300"))
                .andExpect(jsonPath("$.code").value("AUTH429_01"));
        postJson("/login", Map.of("email", "user@example.com", "password", "password1"), 429);
        Member member = members.findByEmail("user@example.com").orElseThrow();
        ReflectionTestUtils.setField(member, "loginLockedUntil", LocalDateTime.now().minusSeconds(1));
        members.save(member);
        login();
        assertThat(members.findByEmail("user@example.com").orElseThrow().getLoginFailures()).isZero();
    }

    @Test
    void adminLoginChecksRoleAndNormalLoginCannotIssueAdminSession() throws Exception {
        postJson("/admin/login", Map.of("email", "user@example.com", "password", "password1"), 401);
        Member admin = Member.createLocal("admin@example.com", passwords.encode("password1"), "관리자", null, null);
        ReflectionTestUtils.setField(admin, "role", MemberRole.ADMIN);
        members.save(admin);
        postJson("/login", Map.of("email", "admin@example.com", "password", "password1"), 401);
        JsonNode result = postJson("/admin/login", Map.of("email", "admin@example.com", "password", "password1"), 200);
        assertThat(result.path("member").path("role").asText()).isEqualTo("ADMIN");
        assertThat(result.path("member").path("memberType").isNull()).isTrue();
        JsonNode user = login();
        mvc.perform(get("/api/v1/admin/example").header("Authorization", "Bearer " + user.path("accessToken").asText()))
                .andExpect(status().isForbidden());
    }

    @Test
    void parallelRefreshAllowsOneRotationThenRevokesReplayedFamily() throws Exception {
        String raw = login().path("refreshToken").asText();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> call = () -> {
            start.await();
            return mvc.perform(post("/api/v1/auth/tokens/refresh").contentType("application/json")
                    .content(json.writeValueAsString(Map.of("refreshToken", raw)))).andReturn().getResponse().getStatus();
        };
        try {
            Future<Integer> a = executor.submit(call);
            Future<Integer> b = executor.submit(call);
            start.countDown();
            assertThat(java.util.List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 401);
            assertThat(sessions.findAll()).allMatch(session -> session.getRevokedAt() != null);
        } finally {
            executor.shutdownNow();
        }
    }
}
