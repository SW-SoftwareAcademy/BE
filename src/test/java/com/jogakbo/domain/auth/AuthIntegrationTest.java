package com.jogakbo.domain.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jogakbo.domain.auth.google.GoogleTokenVerifier;
import com.jogakbo.domain.auth.mail.EmailVerificationSender;
import com.jogakbo.domain.auth.repository.RefreshTokenRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.terms.entity.PublishedTerms;
import com.jogakbo.domain.terms.repository.MemberAgreementRepository;
import com.jogakbo.domain.terms.repository.PublishedTermsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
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
        "springdoc.api-docs.enabled=true",
        "app.auth.artist-terms-ids=ARTIST_TEST_2,ARTIST_TEST_1,ARTIST_TEST_3,ARTIST_TEST_4",
        "app.auth.password-reset-link-base-url=https://test.example.com/reset",
        "spring.datasource.url=${AUTH_TEST_DB_URL:jdbc:h2:mem:auth;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${AUTH_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${AUTH_TEST_DB_USERNAME:sa}", "spring.datasource.password=${AUTH_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${AUTH_TEST_DDL_AUTO:create-drop}",
        "app.jwt.secret=test-jwt-secret-key-with-at-least-32-characters"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@org.springframework.context.annotation.Import(AuthIntegrationTest.ProtectedEndpoint.class)
class AuthIntegrationTest {
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Autowired com.jogakbo.domain.member.repository.MemberSanctionRepository sanctions;

    @Test void googleLoginReadsSuspensionCommittedAfterItsFirstSnapshot() throws Exception {
        publishTerms();
        var begin=beginGoogle("snapshot-google","snapshot-google@example.test");
        postJson("/google/signup",googleSignupBody(begin.path("signupToken").asText()),201);
        long memberId=members.findByEmail("snapshot-google@example.test").orElseThrow().getId();
        long tokens=refreshTokens.count();
        var newTransaction=new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        newTransaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        var sanctionId=new java.util.concurrent.atomic.AtomicReference<Long>();
        org.mockito.Mockito.when(google.verify("google-credential")).thenAnswer(invocation->{
            assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.getCurrentTransactionIsolationLevel())
                    .isEqualTo(java.sql.Connection.TRANSACTION_READ_COMMITTED);
            assertThat(jdbc.queryForObject("select status from members where id=?",String.class,memberId)).isEqualTo("ACTIVE");
            newTransaction.executeWithoutResult(tx->{
                var member=members.findLockedById(memberId).orElseThrow();
                var until=LocalDateTime.now().plusDays(7);member.suspend(until);
                sanctionId.set(sanctions.saveAndFlush(com.jogakbo.domain.member.entity.MemberSanction.suspension(memberId,
                        com.jogakbo.domain.member.entity.MemberSanction.Duration.DAYS_7,"새로 확정된 정지",until,null,null,null,LocalDateTime.now())).getId());
            });
            return new com.jogakbo.domain.auth.google.GoogleTokenPayload("snapshot-google","snapshot-google@example.test",true,"Google",null,"ko");
        });
        try {
            var result=postJson("/google",Map.of("credential","google-credential"),403);
            assertThat(result.path("accountStatus").asText()).isEqualTo("SUSPENDED");
            assertThat(result.path("reason").asText()).isEqualTo("새로 확정된 정지");
            assertThat(result.path("suspendedUntil").asText()).isNotBlank();
            assertThat(refreshTokens.count()).isEqualTo(tokens);
        } finally {if(sanctionId.get()!=null)sanctions.deleteById(sanctionId.get());}
    }

    @Test
    void verifiedGoogleLoginReturnsSuspensionDetailsWithoutIssuingAnotherSession() throws Exception {
        publishTerms();
        var begin=beginGoogle("suspended-google","suspended-google@example.test");
        postJson("/google/signup",googleSignupBody(begin.path("signupToken").asText()),201);
        var member=members.findByEmail("suspended-google@example.test").orElseThrow();
        var until=LocalDateTime.now().plusDays(7);member.suspend(until);members.saveAndFlush(member);
        var sanction=sanctions.saveAndFlush(com.jogakbo.domain.member.entity.MemberSanction.suspension(member.getId(),
                com.jogakbo.domain.member.entity.MemberSanction.Duration.DAYS_7,"이용 정책 안내",until,null,null,null,LocalDateTime.now()));
        try {
            long tokens=refreshTokens.count();
            var result=postJson("/google",Map.of("credential","google-credential"),403);
            assertThat(result.path("accountStatus").asText()).isEqualTo("SUSPENDED");
            assertThat(result.path("reason").asText()).isEqualTo("이용 정책 안내");
            assertThat(result.path("indefinite").asBoolean()).isFalse();
            assertThat(result.path("suspendedUntil").asText()).isNotBlank();
            assertThat(refreshTokens.count()).isEqualTo(tokens);
        } finally {sanctions.delete(sanction);}
    }
    @org.springframework.web.bind.annotation.RestController
    static class ProtectedEndpoint {
        @org.springframework.web.bind.annotation.GetMapping("/protected")
        String get() { return "ok"; }
    }
    @Autowired MockMvc mvc;
    @Autowired ApplicationEventPublisher events;
    @Autowired ObjectMapper json;
    @Autowired MemberRepository members;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired PasswordEncoder passwords;
    @Autowired PublishedTermsRepository terms;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired MemberAgreementRepository agreements;
    @Autowired com.jogakbo.domain.auth.repository.EmailVerificationRepository verifications;
    @Autowired com.jogakbo.domain.auth.repository.GoogleSignupTokenRepository googleTokens;
    @Autowired com.jogakbo.domain.auth.repository.PasswordResetTokenRepository resetTokens;
    @MockitoBean com.jogakbo.domain.auth.mail.PasswordResetSender resetMail;
    @MockitoBean GoogleTokenVerifier google;
    @MockitoBean EmailVerificationSender mail;

    @BeforeEach
    void prepare() {
        jdbc.update("DELETE FROM admin_login_failures");
        refreshTokens.deleteAll();
        members.deleteAll();
        agreements.deleteAll();
        terms.deleteAll();
        verifications.deleteAll();
        googleTokens.deleteAll();
        resetTokens.deleteAll();
        members.save(Member.createLocal("user@example.com", passwords.encode("password1"), "조각보", "KR", "ko"));
    }

    @Test
    void readinessReturnsUnavailableWhileTheAppRefusesTraffic() throws Exception {
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotHaveJsonPath());

        AvailabilityChangeEvent.publish(events, this, ReadinessState.REFUSING_TRAFFIC);
        try {
            mvc.perform(get("/actuator/health/readiness"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.status").value("OUT_OF_SERVICE"));
        } finally {
            AvailabilityChangeEvent.publish(events, this, ReadinessState.ACCEPTING_TRAFFIC);
        }
    }

    void publishTerms() {
        for (String id : java.util.List.of("SERVICE_TERMS", "PRIVACY", "AGE_OVER14", "MARKETING")) {
            terms.save(PublishedTerms.publish(id, "테스트용 " + id,
                    !id.equals("MARKETING"), id.equals("SERVICE_TERMS") || id.equals("PRIVACY"), "테스트 전용 약관 본문"));
        }
    }

    java.util.List<Map<String, Object>> agreementBody() {
        return java.util.List.of("SERVICE_TERMS", "PRIVACY", "AGE_OVER14", "MARKETING").stream()
                .map(id -> Map.<String, Object>of("termsId", id, "agreed", !id.equals("MARKETING")))
                .toList();
    }

    String proof(String email) throws Exception {
        postJson("/email-verifications", Map.of("email", email), 200);
        org.mockito.ArgumentCaptor<String> code = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(mail, org.mockito.Mockito.atLeastOnce())
                .send(org.mockito.ArgumentMatchers.eq(email), code.capture());
        return postJson("/email-verifications/confirm",
                Map.of("email", email, "code", code.getValue()), 200).path("verificationToken").asText();
    }

    Map<String, Object> signupBody(String email, String token, String nickname) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("email", email);
        body.put("verificationToken", token);
        body.put("password", "password1");
        body.put("passwordConfirm", "password1");
        body.put("memberType", "FAN");
        body.put("nickname", nickname);
        body.put("ageGroup", "TWENTIES");
        body.put("countryCode", "KR");
        body.put("agreements", agreementBody());
        return body;
    }

    @Test
    void signupConsumesEmailBoundProofAndPersistsAgreementsAndSessionAtomically() throws Exception {
        publishTerms();
        String token = proof("new@example.com");
        Map<String, Object> body = signupBody("new@example.com", token, "NewFan");
        body.put("agreements", agreementBody().stream().map(a -> {
            Map<String, Object> changed = new java.util.HashMap<>(a);
            if (a.get("termsId").equals("PRIVACY")) changed.put("agreed", false);
            return changed;
        }).toList());
        mvc.perform(post("/api/v1/auth/signup").contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH400_07"));
        assertThat(members.existsByEmail("new@example.com")).isFalse();
        assertThat(verifications.findFirstByEmailOrderByIdDesc("new@example.com").orElseThrow().getConsumedAt()).isNull();
        assertThat(agreements.count()).isZero();
        assertThat(members.findAll().stream().filter(member -> member.getActiveSessionId() != null).count()).isZero();
        body.put("agreements", agreementBody());
        JsonNode session = postJson("/signup", body, 201);
        assertThat(session.path("member").path("displayName").asText()).isEqualTo("NewFan");
        assertThat(agreements.count()).isEqualTo(4);
        assertThat(agreements.findAll()).anyMatch(a -> a.getTermsId().equals("MARKETING") && !a.isAgreed());
        assertThat(verifications.findFirstByEmailOrderByIdDesc("new@example.com").orElseThrow().getConsumedAt()).isNotNull();
        postJson("/signup", body, 400);
        postJson("/email-verifications/confirm", Map.of("email", "new@example.com", "code", "123456"), 400);
        assertThat(members.findAll().stream().filter(member -> member.getActiveSessionId() != null).count()).isEqualTo(1);
        assertThat(passwords.matches("password1", members.findByEmail("new@example.com").orElseThrow().getPassword())).isTrue();
    }

    @Test
    void signupRejectsCrossEmailExpiredAndReplacedProof() throws Exception {
        publishTerms();
        String token = proof("new@example.com");
        postJson("/signup", signupBody("other@example.com", token, "NewFan"), 400);
        org.mockito.ArgumentCaptor<String> code = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(mail).send(org.mockito.ArgumentMatchers.eq("new@example.com"), code.capture());
        String newer = postJson("/email-verifications/confirm", Map.of("email", "new@example.com", "code", code.getValue()), 200)
                .path("verificationToken").asText();
        postJson("/signup", signupBody("new@example.com", token, "NewFan"), 400);
        com.jogakbo.domain.auth.entity.EmailVerification verification = verifications
                .findFirstByEmailOrderByIdDesc("new@example.com").orElseThrow();
        ReflectionTestUtils.setField(verification, "verifiedAt", LocalDateTime.now().minusMinutes(31));
        verifications.save(verification);
        postJson("/signup", signupBody("new@example.com", newer, "NewFan"), 400);
        assertThat(members.count()).isEqualTo(1);
    }

    @Test
    void signupProofOutlivesCodeExpiryAndMissingProofUsesAuthError() throws Exception {
        publishTerms();
        String email = "new@example.com";
        String token = proof(email);
        var record = verifications.findFirstByEmailOrderByIdDesc(email).orElseThrow();
        ReflectionTestUtils.setField(record, "expiresAt", LocalDateTime.now().minusSeconds(1));
        verifications.save(record);
        mvc.perform(post("/api/v1/auth/email-verifications/confirm").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("email", email, "code", lastEmailCode(email)))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH400_04"));
        Map<String, Object> body = signupBody(email, token, "NewFan");
        body.remove("verificationToken");
        mvc.perform(post("/api/v1/auth/signup").contentType("application/json")
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH400_08"));
        body.put("verificationToken", token);
        postJson("/signup", body, 201);
    }

    @Test
    void signupEnforcesConditionalFieldsAndFanArtistNameScopes() throws Exception {
        publishTerms();
        Map<String, Object> body = signupBody("artist@example.com", proof("artist@example.com"), "invalid");
        body.put("memberType", "ARTIST");
        body.put("artistName", " 조각보 ");
        postJson("/signup", body, 400);
        body.remove("nickname");
        body.remove("ageGroup");
        body.remove("countryCode");
        mvc.perform(post("/api/v1/auth/signup").contentType("application/json")
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        body.put("countryCode", "jp");
        body.put("artistName", "조각보 ART 공방A");
        mvc.perform(post("/api/v1/auth/signup").contentType("application/json")
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        body.put("artistName", " 조각보  ART 공방 ");
        JsonNode response = postJson("/signup", body, 201);
        assertThat(response.path("member").path("displayName").asText()).isEqualTo("조각보 ART 공방");
        assertThat(response.path("member").path("role").asText()).isEqualTo("USER");
        assertThat(response.path("member").path("artistStatus").asText()).isEqualTo("NOT_SUBMITTED");
        assertThat(members.findByEmail("artist@example.com").orElseThrow().getCountryCode()).isEqualTo("JP");
        mvc.perform(get("/api/v1/auth/check-name").param("memberType", "ARTIST").param("name", "조각보  ART 공방"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(false))
                .andExpect(jsonPath("$.data.name").value("조각보 ART 공방"));
        mvc.perform(get("/api/v1/auth/check-name").param("memberType", "ARTIST").param("name", "조각보 ART 공방A"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        Map<String, Object> duplicate = signupBody("dup@example.com", proof("dup@example.com"), "조각보");
        mvc.perform(post("/api/v1/auth/signup").contentType("application/json").content(json.writeValueAsString(duplicate)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AUTH409_02"));
    }

    @Test
    void passwordEncoderSupportsLongUnicodeAndExistingBcryptHashes() {
        String password = "가".repeat(60) + "a1";
        assertThat(passwords.matches(password, passwords.encode(password))).isTrue();
        String legacy = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("legacy1");
        assertThat(passwords.matches("legacy1", legacy)).isTrue();
    }

    java.util.List<Integer> parallelPosts(String path, Object first, Object second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            java.util.List<Future<Integer>> results = new java.util.ArrayList<>();
            for (Object body : java.util.List.of(first, second)) {
                results.add(executor.submit(() -> {
                    start.await();
                    return mvc.perform(post("/api/v1/auth" + path).contentType("application/json")
                            .content(json.writeValueAsString(body))).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            return java.util.List.of(results.get(0).get(20, TimeUnit.SECONDS), results.get(1).get(20, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void parallelSignupConsumesProofOnlyOnce() throws Exception {
        publishTerms();
        Map<String, Object> body = signupBody("new@example.com", proof("new@example.com"), "NewFan");
        assertThat(parallelPosts("/signup", body, body)).containsExactlyInAnyOrder(201, 400);
        assertThat(agreements.count()).isEqualTo(4);
        assertThat(members.findAll().stream().filter(member -> member.getActiveSessionId() != null).count()).isEqualTo(1);
    }

    @Test
    void parallelNameCollisionReturnsConflictAndRollsBackLosingSignup() throws Exception {
        publishTerms();
        Map<String, Object> first = signupBody("first@example.com", proof("first@example.com"), "SameFan");
        Map<String, Object> second = signupBody("second@example.com", proof("second@example.com"), "samefan");
        assertThat(parallelPosts("/signup", first, second)).containsExactlyInAnyOrder(201, 409);
        assertThat(agreements.count()).isEqualTo(4);
        assertThat(members.findAll().stream().filter(member -> member.getActiveSessionId() != null).count()).isEqualTo(1);
    }

    JsonNode beginGoogle(String subject, String email) throws Exception {
        org.mockito.Mockito.when(google.verify("google-credential")).thenReturn(
                new com.jogakbo.domain.auth.google.GoogleTokenPayload(subject, email, true, "Google Name", null, "ko"));
        return postJson("/google", Map.of("credential", "google-credential"), 200);
    }

    Map<String, Object> googleSignupBody(String token) {
        Map<String, Object> body = signupBody("ignored@example.com", "ignored", "GoogleFan");
        body.remove("verificationToken");
        body.remove("password");
        body.remove("passwordConfirm");
        body.put("signupToken", token);
        return body;
    }

    @Test
    void googleCreatesMemberOnlyAfterSignupAndThenReturnsExistingSession() throws Exception {
        publishTerms();
        JsonNode begin = beginGoogle("google-subject", "Google@Example.com");
        assertThat(begin.path("status").asText()).isEqualTo("SIGNUP_REQUIRED");
        assertThat(begin.has("session")).isFalse();
        assertThat(members.count()).isEqualTo(1);
        assertThat(members.findAll().stream().filter(member -> member.getActiveSessionId() != null).count()).isZero();
        String token = begin.path("signupToken").asText();
        mvc.perform(get("/protected").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        JsonNode complete = postJson("/google/signup", googleSignupBody(token), 201);
        assertThat(complete.path("member").path("email").asText()).isEqualTo("google@example.com");
        assertThat(members.findByEmail("google@example.com").orElseThrow().getPassword()).isNull();
        assertThat(agreements.count()).isEqualTo(4);
        postJson("/google/signup", googleSignupBody(token), 401);
        postJson("/google/signup/cancel", Map.of("signupToken", token), 200);
        assertThat(members.count()).isEqualTo(2);
        JsonNode existing = beginGoogle("google-subject", "google@example.com");
        assertThat(existing.path("status").asText()).isEqualTo("LOGIN_SUCCESS");
        assertThat(existing.path("session").path("refreshToken").asText()).isNotBlank();
        assertThat(existing.has("signupToken")).isFalse();
        postJson("/login", Map.of("email", "google@example.com", "password", "password1"), 401);
    }

    @Test
    void googleCancelExpiryAndCrossPurposeTokensCannotCompleteSignup() throws Exception {
        publishTerms();
        String token = beginGoogle("subject", "google@example.com").path("signupToken").asText();
        postJson("/google/signup/cancel", Map.of("signupToken", token), 200);
        postJson("/google/signup/cancel", Map.of("signupToken", token), 200);
        postJson("/google/signup/cancel", Map.of("signupToken", "unknown"), 200);
        postJson("/google/signup", googleSignupBody(token), 401);
        String expired = beginGoogle("subject", "google@example.com").path("signupToken").asText();
        var stored = googleTokens.findById(com.jogakbo.domain.auth.service.SecretTokens.hash(expired)).orElseThrow();
        ReflectionTestUtils.setField(stored, "expiresAt", LocalDateTime.now().minusSeconds(1));
        googleTokens.save(stored);
        postJson("/google/signup", googleSignupBody(expired), 401);
        JsonNode session = login();
        postJson("/google/signup", googleSignupBody(session.path("refreshToken").asText()), 401);
        postJson("/tokens/refresh", Map.of("refreshToken", token), 401);
        assertThat(members.count()).isEqualTo(1);
    }

    @Test
    void googleSignupCannotRaceToCreateTwoMembers() throws Exception {
        publishTerms();
        String token = beginGoogle("subject", "google@example.com").path("signupToken").asText();
        Map<String, Object> body = googleSignupBody(token);
        assertThat(parallelPosts("/google/signup", body, body)).containsExactlyInAnyOrder(201, 401);
        assertThat(agreements.count()).isEqualTo(4);
        assertThat(members.findAll().stream().filter(member -> member.getActiveSessionId() != null).count()).isEqualTo(1);
    }

    @Test
    void googleLoginDirectsExistingEmailAccountToEmailLogin() throws Exception {
        org.mockito.Mockito.when(google.verify("google-credential")).thenReturn(
                new com.jogakbo.domain.auth.google.GoogleTokenPayload(
                        "different-subject", "user@example.com", true, "Google Name", null, "ko"));
        mvc.perform(post("/api/v1/auth/google").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("credential", "google-credential"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AUTH409_03"))
                .andExpect(jsonPath("$.message").value("이미 이메일로 가입된 계정입니다. 이메일로 로그인해 주세요."));
    }

    String requestReset() throws Exception {
        JsonNode response = postJson("/password-reset-requests", Map.of("email", " User@Example.com "), 200);
        assertThat(response.path("expiresInSeconds").asLong()).isEqualTo(1800);
        assertThat(response.path("resendAfterSeconds").asLong()).isEqualTo(60);
        org.mockito.ArgumentCaptor<String> token = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(resetMail, org.mockito.Mockito.atLeastOnce())
                .send(org.mockito.ArgumentMatchers.eq("user@example.com"), token.capture());
        return token.getValue();
    }

    void allowResetResend() {
        Member member = members.findByEmail("user@example.com").orElseThrow();
        ReflectionTestUtils.setField(member, "passwordResetSentAt", LocalDateTime.now().minusSeconds(61));
        members.save(member);
    }

    @Test
    void passwordResetRevokesAllDevicesAndRequiresNewPasswordLogin() throws Exception {
        JsonNode first = login();
        JsonNode second = login();
        String raw = requestReset();
        assertThat(resetTokens.findById(raw)).isEmpty();
        JsonNode verified = postJson("/password-reset-tokens/verify", Map.of("token", raw), 200);
        assertThat(verified.path("valid").asBoolean()).isTrue();
        postJson("/password-reset-tokens/verify", Map.of("token", raw), 200);
        postJson("/password-resets", Map.of("token", raw, "password", "newPassword1", "passwordConfirm", "different1"), 400);
        postJson("/password-reset-tokens/verify", Map.of("token", raw), 200);
        JsonNode response = postJson("/password-resets",
                Map.of("token", raw, "password", "newPassword1", "passwordConfirm", "newPassword1"), 200);
        assertThat(response.path("email").asText()).isEqualTo("user@example.com");
        assertThat(response.has("accessToken")).isFalse();
        for (JsonNode device : java.util.List.of(first, second)) {
            mvc.perform(get("/protected").header("Authorization", "Bearer " + device.path("accessToken").asText()))
                    .andExpect(status().isUnauthorized());
            postJson("/tokens/refresh", Map.of("refreshToken", device.path("refreshToken").asText()), 401);
        }
        postJson("/password-resets", Map.of("token", raw, "password", "newPassword1", "passwordConfirm", "newPassword1"), 400);
        postJson("/password-reset-tokens/verify", Map.of("token", raw), 400);
        postJson("/login", Map.of("email", "user@example.com", "password", "password1"), 401);
        postJson("/login", Map.of("email", "user@example.com", "password", "newPassword1"), 200);
    }

    @Test
    void resetResendRateLimitAndExpiryDoNotModifySessions() throws Exception {
        login();
        String old = requestReset();
        mvc.perform(post("/api/v1/auth/password-reset-requests").contentType("application/json")
                        .content("{\"email\":\"user@example.com\"}"))
                .andExpect(status().isOk()).andExpect(header().doesNotExist("Retry-After"));
        allowResetResend();
        String current = requestReset();
        assertThat(current).isNotEqualTo(old);
        postJson("/password-reset-tokens/verify", Map.of("token", old), 400);
        var stored = resetTokens.findById(com.jogakbo.domain.auth.service.SecretTokens.hash(current)).orElseThrow();
        ReflectionTestUtils.setField(stored, "expiresAt", LocalDateTime.now().minusSeconds(1));
        resetTokens.save(stored);
        mvc.perform(post("/api/v1/auth/password-reset-tokens/verify").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("token", current))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH400_06"));
        postJson("/password-resets", Map.of("token", current, "password", "newPassword1", "passwordConfirm", "newPassword1"), 400);
        assertThat(members.findAll()).allMatch(member -> member.getActiveSessionId() != null);
        assertThat(passwords.matches("password1", members.findByEmail("user@example.com").orElseThrow().getPassword())).isTrue();
    }

    @Test
    void withdrawnAccountGetsTheSameResetRequestResponseWithoutSendingAnotherLink() throws Exception {
        String email = "user@example.com";
        String body = json.writeValueAsString(Map.of("email", email));
        var active = mvc.perform(post("/api/v1/auth/password-reset-requests")
                        .contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn().getResponse();

        Member member = members.findByEmail(email).orElseThrow();
        member.withdraw();
        members.saveAndFlush(member);
        var withdrawn = mvc.perform(post("/api/v1/auth/password-reset-requests")
                        .contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn().getResponse();

        assertThat(json.readTree(withdrawn.getContentAsByteArray())).isEqualTo(json.readTree(active.getContentAsByteArray()));
        org.mockito.Mockito.verify(resetMail).send(org.mockito.ArgumentMatchers.eq(email), org.mockito.ArgumentMatchers.anyString());
        assertThat(resetTokens.findAll()).singleElement().satisfies(token -> assertThat(token.getInvalidatedAt()).isNull());
    }

    @Test
    void resetMailFailurePreservesOldLinkAndDoesNotStartCooldown() throws Exception {
        String old = requestReset();
        allowResetResend();
        org.mockito.Mockito.doThrow(new org.springframework.mail.MailSendException("test SMTP failure"))
                .when(resetMail).send(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
        mvc.perform(post("/api/v1/auth/password-reset-requests").contentType("application/json")
                        .content("{\"email\":\"user@example.com\"}"))
                .andExpect(status().isOk());
        postJson("/password-reset-tokens/verify", Map.of("token", old), 200);
        assertThat(resetTokens.count()).isEqualTo(1);
        assertThat(members.findByEmail("user@example.com").orElseThrow().getPasswordResetSentAt())
                .isBefore(LocalDateTime.now().minusSeconds(60));
    }

    @Test
    void resetConcealsMissingAndGoogleOnlyAccountsAndRejectsOtherTokenTypes() throws Exception {
        JsonNode absent = postJson("/password-reset-requests", Map.of("email", "absent@example.com"), 200);
        members.save(Member.createGoogle("google@example.com", "subject", "GoogleFan", null));
        mvc.perform(post("/api/v1/auth/password-reset-requests").contentType("application/json")
                        .content("{\"email\":\"google@example.com\"}"))
                .andExpect(status().isOk());
        assertThat(postJson("/password-reset-requests", Map.of("email", "google@example.com"), 200)).isEqualTo(absent);
        assertThat(postJson("/password-reset-requests", Map.of("email", "user@example.com"), 200)).isEqualTo(absent);
        assertThat(postJson("/password-reset-requests", Map.of("email", "user@example.com"), 200)).isEqualTo(absent);
        allowResetResend();
        JsonNode session = login();
        postJson("/password-reset-tokens/verify", Map.of("token", session.path("refreshToken").asText()), 400);
        String reset = requestReset();
        postJson("/tokens/refresh", Map.of("refreshToken", reset), 401);
        mvc.perform(get("/protected").header("Authorization", "Bearer " + reset)).andExpect(status().isUnauthorized());
    }

    @Test
    void parallelResetConsumesTokenOnceAndParallelMailRequestSendsOnce() throws Exception {
        Map<String, Object> mailRequest = Map.of("email", "user@example.com");
        assertThat(parallelPosts("/password-reset-requests", mailRequest, mailRequest))
                .containsExactlyInAnyOrder(200, 200);
        org.mockito.ArgumentCaptor<String> token = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(resetMail).send(org.mockito.ArgumentMatchers.eq("user@example.com"), token.capture());
        Map<String, Object> body = Map.of("token", token.getValue(), "password", "newPassword1", "passwordConfirm", "newPassword1");
        assertThat(parallelPosts("/password-resets", body, body)).containsExactlyInAnyOrder(200, 400);
    }

    @Test
    void suspendedAccountsAndExpiredRefreshCannotAuthenticate() throws Exception {
        JsonNode session = login();
        Member member = members.findByEmail("user@example.com").orElseThrow();
        ReflectionTestUtils.setField(member, "status", com.jogakbo.domain.member.entity.MemberStatus.SUSPENDED);
        members.save(member);
        mvc.perform(get("/protected").header("Authorization", "Bearer " + session.path("accessToken").asText()))
                .andExpect(status().isUnauthorized());
        assertThat(postJson("/login",Map.of("email","user@example.com","password","wrong"),401).has("accountStatus")).isFalse();
        var suspended = postJson("/login", Map.of("email", "user@example.com", "password", "password1"), 403);
        assertThat(suspended.path("accountStatus").asText()).isEqualTo("SUSPENDED");
        assertThat(suspended.path("indefinite").asBoolean()).isTrue();
        postJson("/tokens/refresh", Map.of("refreshToken", session.path("refreshToken").asText()), 403);
        ReflectionTestUtils.setField(member, "status", com.jogakbo.domain.member.entity.MemberStatus.ACTIVE);
        members.save(member);
        var token = refreshTokens.findById(com.jogakbo.domain.auth.service.SecretTokens.hash(
                session.path("refreshToken").asText())).orElseThrow();
        ReflectionTestUtils.setField(token, "expiresAt", LocalDateTime.now().minusSeconds(1));
        refreshTokens.save(token);
        postJson("/tokens/refresh", Map.of("refreshToken", session.path("refreshToken").asText()), 401);
    }

    @Test
    void validatesRequestsAndPreservesCommonErrorEnvelope() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType("application/json").content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400_01"))
                .andExpect(jsonPath("$.success").value(false)).andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content("{\"email\":\"bad\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        postJson("/logout", Map.of("refreshToken", ""), 400);
        postJson("/google/signup/cancel", Map.of("signupToken", ""), 400);
        postJson("/password-reset-tokens/verify", Map.of("token", ""), 400);
    }

    void allowEmailResend(String email) {
        var latest = verifications.findFirstByEmailOrderByIdDesc(email).orElseThrow();
        mvcTimeCreatedAt(latest, LocalDateTime.now().minusSeconds(61));
    }

    void mvcTimeCreatedAt(com.jogakbo.domain.auth.entity.EmailVerification verification, LocalDateTime time) {
        // createdAt is immutable in JPA; adjust the clock fixture directly in the test DB.
        new org.springframework.jdbc.core.JdbcTemplate(dataSource).update(
                "update email_verifications set last_sent_at = ? where id = ?", time, verification.getId());
    }

    @Autowired javax.sql.DataSource dataSource;

    String lastEmailCode(String email) {
        org.mockito.ArgumentCaptor<String> code = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(mail, org.mockito.Mockito.atLeastOnce())
                .send(org.mockito.ArgumentMatchers.eq(email), code.capture());
        return code.getValue();
    }

    @Test
    void emailResendCooldownAndDailyQuotaBlockSendingBeforeSideEffects() throws Exception {
        String email = "new@example.com";
        for (int sent = 0; sent < 10; sent++) {
            if (sent > 0) allowEmailResend(email);
            postJson("/email-verifications", Map.of("email", email), 200);
        }
        allowEmailResend(email);
        mvc.perform(post("/api/v1/auth/email-verifications").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("email", email))))
                .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("AUTH429_02"));
        org.mockito.Mockito.verify(mail, org.mockito.Mockito.times(10))
                .send(org.mockito.ArgumentMatchers.eq(email), org.mockito.ArgumentMatchers.anyString());
        assertThat(verifications.count()).isEqualTo(1);
        var quota = verifications.findFirstByEmailOrderByIdDesc(email).orElseThrow();
        // A previous calendar day opens a new daily quota.
        ReflectionTestUtils.setField(quota, "windowStartedAt", LocalDateTime.now().minusDays(1));
        verifications.save(quota);
        postJson("/email-verifications", Map.of("email", email), 200);
        assertThat(verifications.findFirstByEmailOrderByIdDesc(email).orElseThrow().getSentCount()).isEqualTo(1);
    }

    @Test
    void concurrentFirstEmailSendsOnlyOnceAndMailFailureDoesNotConsumeQuota() throws Exception {
        String email = "new@example.com";
        Map<String, String> body = Map.of("email", email);
        assertThat(parallelPosts("/email-verifications", body, body)).containsExactlyInAnyOrder(200, 429);
        assertThat(verifications.count()).isEqualTo(1);
        assertThat(verifications.findFirstByEmailOrderByIdDesc(email).orElseThrow().getSentCount()).isEqualTo(1);
        org.mockito.Mockito.verify(mail).send(org.mockito.ArgumentMatchers.eq(email), org.mockito.ArgumentMatchers.anyString());
        allowEmailResend(email);
        org.mockito.Mockito.doThrow(new org.springframework.mail.MailSendException("test SMTP failure"))
                .when(mail).send(org.mockito.ArgumentMatchers.eq(email), org.mockito.ArgumentMatchers.anyString());
        postJson("/email-verifications", body, 500);
        assertThat(verifications.findFirstByEmailOrderByIdDesc(email).orElseThrow().getSentCount()).isEqualTo(1);
        assertThat(verifications.count()).isEqualTo(1);
    }

    @Test
    void wrongEmailCodeAttemptsCommitAndInvalidateRecordAndPreviouslyIssuedProof() throws Exception {
        String email = "new@example.com";
        String token = proof(email);
        String correct = lastEmailCode(email);
        String wrong = correct.equals("000000") ? "000001" : "000000";
        for (int failure = 1; failure <= 5; failure++) {
            var result = mvc.perform(post("/api/v1/auth/email-verifications/confirm").contentType("application/json")
                            .content(json.writeValueAsString(Map.of("email", email, "code", wrong))))
                    .andExpect(status().isBadRequest());
            if (failure < 5) {
                result.andExpect(jsonPath("$.code").value("AUTH400_03"))
                        .andExpect(jsonPath("$.data.failedAttempts").value(failure))
                        .andExpect(jsonPath("$.data.maxAttempts").value(5));
            } else {
                result.andExpect(jsonPath("$.code").value("AUTH400_10"));
            }
            assertThat(verifications.findFirstByEmailOrderByIdDesc(email).orElseThrow().getFailedAttempts()).isEqualTo(failure);
        }
        var record = verifications.findFirstByEmailOrderByIdDesc(email).orElseThrow();
        assertThat(record.getInvalidatedAt()).isNotNull();
        assertThat(record.getProofHash()).isNull();
        mvc.perform(post("/api/v1/auth/email-verifications/confirm").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("email", email, "code", correct))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH400_10"));
        publishTerms();
        postJson("/signup", signupBody(email, token, "NewFan"), 400);
    }

    @Test
    void parallelWrongEmailCodesAreCountedWithoutLostUpdates() throws Exception {
        String email = "new@example.com";
        postJson("/email-verifications", Map.of("email", email), 200);
        String wrong = lastEmailCode(email).equals("000000") ? "000001" : "000000";
        var body = Map.of("email", email, "code", wrong);
        assertThat(parallelPosts("/email-verifications/confirm", body, body)).containsExactly(400, 400);
        assertThat(verifications.findFirstByEmailOrderByIdDesc(email).orElseThrow().getFailedAttempts()).isEqualTo(2);
    }

    @Test
    void reusedPasswordDoesNotConsumeResetTokenOrRevokeSessions() throws Exception {
        login();
        String raw = requestReset();
        mvc.perform(post("/api/v1/auth/password-resets").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("token", raw, "password", "password1", "passwordConfirm", "password1"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH400_09"));
        postJson("/password-reset-tokens/verify", Map.of("token", raw), 200);
        assertThat(members.findAll()).allMatch(member -> member.getActiveSessionId() != null);
        postJson("/password-resets", Map.of("token", raw, "password", "newPassword1", "passwordConfirm", "newPassword1"), 200);
    }

    @Test
    void fanSignupRequiresCountryForBothEmailAndGoogle() throws Exception {
        publishTerms();
        String email = "new@example.com";
        Map<String, Object> body = signupBody(email, proof(email), "NewFan");
        body.remove("countryCode");
        mvc.perform(post("/api/v1/auth/signup").contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        assertThat(members.existsByEmail(email)).isFalse();
        assertThat(agreements.count()).isZero();
        body.put("countryCode", "KR");
        postJson("/signup", body, 201);
        String token = beginGoogle("new-subject", "google@example.com").path("signupToken").asText();
        Map<String, Object> googleBody = googleSignupBody(token);
        googleBody.remove("countryCode");
        postJson("/google/signup", googleBody, 400);
        googleBody.put("countryCode", "US");
        postJson("/google/signup", googleBody, 201);
        String artistToken = beginGoogle("artist-subject", "artist-google@example.com").path("signupToken").asText();
        Map<String, Object> artistBody = googleSignupBody(artistToken);
        artistBody.put("memberType", "ARTIST");
        artistBody.put("artistName", "Google Art");
        artistBody.remove("nickname");
        artistBody.remove("ageGroup");
        artistBody.remove("countryCode");
        mvc.perform(post("/api/v1/auth/google/signup").contentType("application/json")
                        .content(json.writeValueAsString(artistBody)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        artistBody.put("countryCode", "US");
        artistBody.put("artistName", "Google Arts");
        mvc.perform(post("/api/v1/auth/google/signup").contentType("application/json")
                        .content(json.writeValueAsString(artistBody)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        artistBody.put("artistName", "Google Art");
        JsonNode artist = postJson("/google/signup", artistBody, 201);
        assertThat(artist.path("member").path("displayName").asText()).isEqualTo("Google Art");
    }

    @Test
    @org.springframework.security.test.context.support.WithMockUser
    void swaggerExplainsEveryAuthApiAndListsNameQueryParameters() throws Exception {
        String document = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode paths = json.readTree(document).path("paths");
        int authApis = 0;
        for (var entry : paths.properties()) {
            if (!entry.getKey().startsWith("/api/v1/auth/")) continue;
            for (var method : entry.getValue().properties()) {
                JsonNode operation = method.getValue();
                assertThat(operation.path("summary").asText()).isNotBlank();
                assertThat(operation.path("description").asText()).isNotBlank();
                assertThat(operation.path("tags").toString()).contains("Auth");
                if (method.getKey().equals("post")) {
                    JsonNode request = operation.path("requestBody").path("content").path("application/json");
                    assertThat(request.path("example").isObject()).as("%s JSON example", entry.getKey()).isTrue();
                    assertThat(request.path("schema").path("$ref").asText()).as("%s schema", entry.getKey()).isNotBlank();
                }
                authApis++;
            }
        }
        assertThat(authApis).isEqualTo(14);
        assertThat(paths.has("/api/v1/auth/terms")).isFalse();
        JsonNode termsOperation = paths.path("/api/v1/terms").path("get");
        assertThat(termsOperation.path("tags").toString()).contains("Terms");
        JsonNode group = termsOperation.path("parameters").get(0);
        assertThat(group.path("name").asText()).isEqualTo("group");
        assertThat(group.path("required").asBoolean()).isFalse();
        assertThat(group.path("schema").has("default")).isFalse();
        assertThat(group.path("schema").path("enum").toString()).isEqualTo("[\"SIGNUP\",\"ARTIST\"]");
        assertThat(paths.has("/api/v1/auth/check-email")).isFalse();
        assertThat(paths.has("/api/v1/auth/check-nickname")).isFalse();
        assertThat(paths.has("/api/v1/auth/check-artist-name")).isFalse();
        JsonNode nameQuery = paths.path("/api/v1/auth/check-name").path("get").path("parameters");
        assertThat(nameQuery).anySatisfy(parameter -> {
            assertThat(parameter.path("name").asText()).isEqualTo("name");
            assertThat(parameter.path("in").asText()).isEqualTo("query");
            assertThat(parameter.path("required").asBoolean()).isTrue();
            assertThat(parameter.path("schema").path("example").asText()).isEqualTo("one");
        });
        assertThat(nameQuery).anySatisfy(parameter -> {
            assertThat(parameter.path("name").asText()).isEqualTo("memberType");
            assertThat(parameter.path("schema").path("example").asText()).isEqualTo("FAN");
        });
    }

    @Test
    @org.springframework.security.test.context.support.WithMockUser
    void swaggerExamplesWorkForEmailSignupAndLogin() throws Exception {
        publishTerms();
        String document = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode paths = json.readTree(document).path("paths");
        ObjectNode send = swaggerRequestExample(paths, "/email-verifications");
        String email = send.path("email").asText();

        postJson("/email-verifications", send, 200);
        var confirm = swaggerRequestExample(paths, "/email-verifications/confirm");
        confirm.put("code", lastEmailCode(email));
        JsonNode proof = postJson("/email-verifications/confirm", confirm, 200);

        var signup = swaggerRequestExample(paths, "/signup");
        signup.put("verificationToken", proof.path("verificationToken").asText());
        assertThat(signup.path("agreements")).allMatch(agreement -> !agreement.has("version"));
        assertThat(swaggerRequestExample(paths, "/google/signup").path("agreements"))
                .allMatch(agreement -> !agreement.has("version"));
        postJson("/signup", signup, 201);
        var login = swaggerRequestExample(paths, "/login");
        JsonNode session = postJson("/login", login, 200);
        assertThat(session.path("member").path("email").asText()).isEqualTo(email);
        assertThat(session.path("member").path("displayName").asText()).isEqualTo("one");
    }

    private ObjectNode swaggerRequestExample(JsonNode paths, String path) {
        return ((ObjectNode) paths.path("/api/v1/auth" + path)
                .path("post").path("requestBody").path("content").path("application/json").path("example")).deepCopy();
    }

    @Test
    void availabilityNormalizesNamesAndSeparatesSignupTypes() throws Exception {
        mvc.perform(get("/api/v1/auth/check-name").param("memberType", "FAN").param("name", " 조각보 "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(false))
                .andExpect(jsonPath("$.data.name").value("조각보"));
        mvc.perform(get("/api/v1/auth/check-name").param("memberType", "ARTIST").param("name", "조각보"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(true));
        mvc.perform(get("/api/v1/auth/check-name").param("memberType", "FAN").param("name", "공백 불가"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get("/api/v1/auth/check-name").param("name", "NewFan"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get("/api/v1/auth/check-name").param("memberType", "FAN"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        postJson("/email-verifications", Map.of("email", " USER@Example.com "), 409);
        assertThat(verifications.count()).isZero();
        org.mockito.Mockito.verifyNoInteractions(mail);
    }

    @Test
    void termsReturnEmptyUntilTheSelectedGroupIsPublished() throws Exception {
        mvc.perform(get("/api/v1/terms").param("group", "OTHER"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get("/api/v1/terms")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.terms.length()").value(0));

        terms.save(PublishedTerms.publish("SERVICE_TERMS",
                "테스트용 서비스 이용약관", true, true, "테스트 전용 약관 본문"));
        mvc.perform(get("/api/v1/terms").param("group", "SIGNUP")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.terms.length()").value(0));
        publishTerms();
        mvc.perform(get("/api/v1/terms").param("group", "ARTIST")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.terms.length()").value(0));
        for (String id : java.util.List.of("ARTIST_TEST_1", "ARTIST_TEST_2", "ARTIST_TEST_3", "ARTIST_TEST_4")) {
            terms.save(PublishedTerms.publish(id, "테스트용 " + id,
                    true, true, "테스트 전용 작가 약관 본문"));
        }
        mvc.perform(get("/api/v1/terms").param("group", "ARTIST")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.terms.length()").value(4))
                .andExpect(jsonPath("$.data.terms[0].termsId").value("ARTIST_TEST_2"));
        mvc.perform(get("/api/v1/terms")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.terms.length()").value(4))
                .andExpect(jsonPath("$.data.terms[0].termsId").value("SERVICE_TERMS"))
                .andExpect(jsonPath("$.data.terms[0].version").doesNotExist())
                .andExpect(jsonPath("$.data.terms[3].required").value(false))
                .andExpect(jsonPath("$.data.terms[3].content").isEmpty());
        mvc.perform(get("/api/v1/terms").param("group", "")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.terms[0].termsId").value("SERVICE_TERMS"));
        postJson("/signup", signupBody("terms@example.com", proof("terms@example.com"), "TermsFan"), 201);
    }

    @Test
    void termsUseRegisteredTranslationsAndNeverDropAnUntranslatedItem() throws Exception {
        publishTerms();
        PublishedTerms service = PublishedTerms.publish("SERVICE_TERMS", "테스트용 SERVICE_TERMS", true, true, "테스트 전용 약관 본문");
        service.translate("en", "Test terms", "Test body");
        service.translate("ja", "テスト規約", "テスト本文");
        terms.save(service);
        PublishedTerms age = PublishedTerms.publish("AGE_OVER14", "테스트용 AGE_OVER14", true, false, null);
        age.translate("en", "I am 14 or older", null);
        terms.save(age);
        for (String lang : java.util.List.of("en", "fil")) {
            mvc.perform(get("/api/v1/terms").param("lang", lang)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.terms.length()").value(4))
                    .andExpect(jsonPath("$.data.terms[0].termsId").value("SERVICE_TERMS"))
                    .andExpect(jsonPath("$.data.terms[0].title").value("Test terms"))
                    .andExpect(jsonPath("$.data.terms[0].content").value("Test body"))
                    .andExpect(jsonPath("$.data.terms[1].title").value("테스트용 PRIVACY"))
                    .andExpect(jsonPath("$.data.terms[2].title").value("I am 14 or older"))
                    .andExpect(jsonPath("$.data.terms[2].content").isEmpty());
        }
        mvc.perform(get("/api/v1/terms").param("lang", "ja")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.terms[0].content").value("テスト本文"))
                .andExpect(jsonPath("$.data.terms[2].title").value("테스트용 AGE_OVER14"));
        for (var request : java.util.List.of(get("/api/v1/terms"), get("/api/v1/terms").param("lang", "ko"))) {
            mvc.perform(request).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.terms[0].title").value("테스트용 SERVICE_TERMS"))
                    .andExpect(jsonPath("$.data.terms[0].content").value("테스트 전용 약관 본문"));
        }
        mvc.perform(get("/api/v1/terms").param("lang", "fr")).andExpect(status().isBadRequest());
        postJson("/signup", signupBody("translated@example.com", proof("translated@example.com"), "TransFan"), 201);
    }

    @Test
    void signupWaitsForPublishedTermsWithoutConsumingEmailProof() throws Exception {
        String email = "unpublished@example.com";
        Map<String, Object> body = signupBody(email, proof(email), "TermsFan");
        mvc.perform(post("/api/v1/auth/signup").contentType("application/json")
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AUTH503_01"));
        assertThat(members.existsByEmail(email)).isFalse();
        assertThat(agreements.count()).isZero();
        assertThat(members.findAll().stream().filter(member -> member.getActiveSessionId() != null).count()).isZero();
        assertThat(verifications.findFirstByEmailOrderByIdDesc(email).orElseThrow().getConsumedAt()).isNull();

        publishTerms();
        // Older clients may still send previously documented version fields.
        body.put("agreements", agreementBody().stream().map(agreement -> {
            Map<String, Object> legacy = new java.util.HashMap<>(agreement);
            legacy.put("version", "old");
            return legacy;
        }).toList());
        postJson("/signup", body, 201);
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
    void refreshReplayRevokesItsSessionAndLogoutIsIdempotent() throws Exception {
        JsonNode first = login();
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
        JsonNode otherDevice = login();
        postJson("/tokens/refresh", Map.of("refreshToken", refresh), 401);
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
        mvc.perform(post("/api/v1/auth/admin/login").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("email", "user@example.com", "password", "password1"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH403_02"));
        for (int count = 0; count < 4; count++) {
            postJson("/admin/login", Map.of("email", "user@example.com", "password", "wrong"), 401);
        }
        postJson("/admin/login", Map.of("email", "user@example.com", "password", "wrong"), 429);
        assertThat(members.findByEmail("user@example.com").orElseThrow().getLoginFailures()).isZero();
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
    void adminLoginReturnsRemainingAttemptsAndLocksForThirtyMinutes() throws Exception {
        Member admin = Member.createLocal("admin@example.com", passwords.encode("password1"), "관리자", null, null);
        ReflectionTestUtils.setField(admin, "role", MemberRole.ADMIN);
        members.save(admin);
        mvc.perform(post("/api/v1/auth/admin/login").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("email", "unknown@example.com", "password", "wrong"))))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.data.remainingAttempts").value(4));
        Map<String, String> wrong = Map.of("email", "admin@example.com", "password", "wrong");
        for (int remaining = 4; remaining > 0; remaining--) {
            assertThat(postJson("/admin/login", wrong, 401).path("remainingAttempts").asInt()).isEqualTo(remaining);
        }
        mvc.perform(post("/api/v1/auth/admin/login").contentType("application/json")
                        .content(json.writeValueAsString(wrong)))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "1800"))
                .andExpect(jsonPath("$.code").value("AUTH429_01"));
        postJson("/admin/login", Map.of("email", "admin@example.com", "password", "password1"), 429);
    }

    @Test
    void unknownAdminEmailHasTheSameFailureContractAndLockAsAnAdmin() throws Exception {
        Member admin = Member.createLocal("admin@example.com", passwords.encode("password1"), "관리자", null, null);
        ReflectionTestUtils.setField(admin, "role", MemberRole.ADMIN);
        members.save(admin);
        for (int attempt=1; attempt<=6; attempt++) {
            int expected=attempt<5?401:429;
            var known=mvc.perform(post("/api/v1/auth/admin/login").contentType("application/json")
                    .content(json.writeValueAsString(Map.of("email","admin@example.com","password","wrong"))))
                    .andExpect(status().is(expected)).andReturn().getResponse();
            var unknown=mvc.perform(post("/api/v1/auth/admin/login").contentType("application/json")
                    .content(json.writeValueAsString(Map.of("email"," UNKNOWN@EXAMPLE.COM ","password","wrong"))))
                    .andExpect(status().is(expected)).andReturn().getResponse();
            assertThat(json.readTree(unknown.getContentAsString())).isEqualTo(json.readTree(known.getContentAsString()));
            if(attempt>=5) assertThat(Long.parseLong(unknown.getHeader("Retry-After"))).isBetween(1798L,1800L);
        }
        assertThat(jdbc.queryForObject("SELECT email_hash FROM admin_login_failures",String.class)).matches("[0-9a-f]{64}");
        jdbc.update("UPDATE admin_login_failures SET locked_until='2000-01-01 00:00:00'");
        assertThat(postJson("/admin/login",Map.of("email","unknown@example.com","password","wrong"),401)
                .path("remainingAttempts").asInt()).isEqualTo(4);
    }

    @Test
    void concurrentFirstAttemptsForUnknownAdminEmailShareOneCounter() throws Exception {
        var executor=Executors.newFixedThreadPool(5);
        var start=new CountDownLatch(1);
        try {
            var futures=new java.util.ArrayList<Future<Integer>>();
            for(int i=0;i<5;i++) futures.add(executor.submit(()->{
                start.await();
                return mvc.perform(post("/api/v1/auth/admin/login").contentType("application/json")
                        .content("{\"email\":\"concurrent@example.test\",\"password\":\"wrong\"}"))
                        .andReturn().getResponse().getStatus();
            }));
            start.countDown();
            var statuses=new java.util.ArrayList<Integer>();
            for(var future:futures)statuses.add(future.get(30,TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(401,401,401,401,429);
            assertThat(jdbc.queryForObject("SELECT failed_attempts FROM admin_login_failures",Integer.class)).isEqualTo(5);
        } finally { executor.shutdownNow(); }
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
            assertThat(members.findAll()).allMatch(member -> member.getActiveSessionId() == null);
        } finally {
            executor.shutdownNow();
        }
    }
}
