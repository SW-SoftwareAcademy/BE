package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.project.dto.request.ProjectRegistration;
import com.jogakbo.domain.project.repository.ProjectCountryRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:common_operations;MODE=MySQL;DB_CLOSE_DELAY=-1}")
class CommonOperationIntegrationTest extends ProjectLifecycleTestSupport {
    static final String SETTINGS = "/api/v1/admin/operation-settings";
    @TempDir static Path uploads;
    @Autowired ProjectCountryRepository destinations;
    @DynamicPropertySource static void files(DynamicPropertyRegistry r) { r.add("app.files.storage-directory", () -> uploads.toString()); }

    @BeforeEach void clearSettings() {
        jdbc.update("DELETE FROM operation_audit_logs");
        jdbc.update("DELETE FROM project_shipping_policies");
    }

    @Test
    void dutiesRatesAreVersionedPreservedAndOnlyCopiedToNewProjects() throws Exception {
        String admin=admin();
        String artist=artist();
        mvc.perform(patch(SETTINGS+"/shipping").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0,\"countries\":[{\"countryCode\":\"JP\",\"tiers\":[{\"fromQuantity\":1,\"feePerUnit\":3000}],\"dutiesTaxRate\":0.125}]}"))
                .andExpect(status().isOk());
        var body=registrationBody(upload(artist));
        long oldId=json.readTree(mvc.perform(register(artist,body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).at("/data/projectId").asLong();
        assertThat(destinations.findByProjectIdAndCountryCode(oldId,"JP").orElseThrow().getDutiesTaxRate()).isEqualByComparingTo("0.125");
        mvc.perform(toggle(admin,"JP",false,1)).andExpect(status().isOk());
        mvc.perform(toggle(admin,"JP",true,2)).andExpect(status().isOk());
        shipping(admin,3,2500); // Omitted dutiesTaxRate preserves the value through both kinds of policy updates.
        mvc.perform(get(SETTINGS).header("Authorization",admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shipping[0].dutiesTaxRate").value(0.125))
                .andExpect(jsonPath("$.data.updatedByName").isNotEmpty())
                .andExpect(jsonPath("$.data.paymentPolicy.feeRate").value(0.1))
                .andExpect(jsonPath("$.data.paymentPolicy.cardSettlementWithinDays").value(3))
                .andExpect(jsonPath("$.data.paymentPolicy.reminderIntervalHours").value(12))
                .andExpect(jsonPath("$.data.paymentPolicy.maxAutomaticRetries").isEmpty());
        for(String rate:List.of("-0.1","1.0001","0.12345"))mvc.perform(patch(SETTINGS+"/shipping")
                .header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":4,\"countries\":[{\"countryCode\":\"JP\",\"tiers\":[{\"fromQuantity\":1,\"feePerUnit\":2500}],\"dutiesTaxRate\":"+rate+"}]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch(SETTINGS+"/shipping").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":4,\"countries\":[{\"countryCode\":\"JP\",\"tiers\":[{\"fromQuantity\":1,\"feePerUnit\":2500}],\"dutiesTaxRate\":0}]}"))
                .andExpect(status().isOk());
        long newId=json.readTree(mvc.perform(post(PROJECTS).header("Authorization",artist)
                .header("Idempotency-Key","new-duty-policy").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).at("/data/projectId").asLong();
        assertThat(destinations.findByProjectIdAndCountryCode(newId,"JP").orElseThrow().getDutiesTaxRate()).isEqualByComparingTo("0");
        assertThat(destinations.findByProjectIdAndCountryCode(oldId,"JP").orElseThrow().getDutiesTaxRate()).isEqualByComparingTo("0.125");
        mvc.perform(patch(SETTINGS+"/shipping").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":4,\"countries\":[{\"countryCode\":\"JP\",\"tiers\":[{\"fromQuantity\":1,\"feePerUnit\":2500}],\"dutiesTaxRate\":0.9}]}"))
                .andExpect(status().isConflict());
    }

    @Test
    void togglesOnlyNewShippingAndPreservesResidenceOldProjectsAndDisabledStateAcrossFeeUpdates() throws Exception {
        String admin = admin();
        long version = shipping(admin, 0, 3000);
        long oldProject = saveProject("RECRUITING", 0);
        destination(oldProject, "JP", 4);
        mvc.perform(toggle(admin, "JP", false, version)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(++version))
                .andExpect(jsonPath("$.data.effectiveScope").value("NEW_PROJECTS"));
        mvc.perform(get("/api/v1/countries")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countries.length()").value(4))
                .andExpect(jsonPath("$.data.countries[0].countryCode").value("JP"))
                .andExpect(jsonPath("$.data.countries[0].usdcAvailable").value(true))
                .andExpect(jsonPath("$.data.countries[0].shippingSupported").value(false))
                .andExpect(jsonPath("$.data.registrationPolicy.shippingCountries").isEmpty());
        version = shipping(admin, version, 1800);
        mvc.perform(get(SETTINGS).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countries[0].enabled").value(false))
                .andExpect(jsonPath("$.data.shipping[0].tiers[0].feePerUnit").value(1800))
                .andExpect(jsonPath("$.data.countries[3].toggleAllowed").value(false));
        mvc.perform(toggle(admin, "JP", true, version)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/countries")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countries[0].shippingSupported").value(true))
                .andExpect(jsonPath("$.data.registrationPolicy.shippingCountries[0].shippingTiers[0].feePerUnit").value(1800));
        assertThat(jdbc.queryForObject("SELECT quantity FROM project_countries WHERE project_id = ?", Integer.class, oldProject)).isEqualTo(4);
        assertThat(destinations.findByProjectIdAndCountryCode(oldProject, "JP").orElseThrow()
                .getSortedShippingTiers().getFirst().feePerUnit()).isEqualTo(1000);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM operation_audit_logs", Long.class)).isEqualTo(4);
    }

    @Test
    void validatesAdminScopeVersionsBlockedCountriesAndNoOpWithoutExtraHistory() throws Exception {
        String admin = admin();
        mvc.perform(toggle(null, "JP", false, 0)).andExpect(status().isUnauthorized());
        mvc.perform(toggle(bearer(saveMember(MemberType.FAN)), "JP", false, 0)).andExpect(status().isForbidden());
        for (String code : List.of("KR", "CN", "TH")) mvc.perform(toggle(admin, code, true, 0))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OPERATION409_50"));
        mvc.perform(toggle(admin, "ZZ", true, 0)).andExpect(status().isNotFound());
        mvc.perform(toggle(admin, "jp", false, 0)).andExpect(status().isBadRequest());
        mvc.perform(patch(SETTINGS + "/countries/JP").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}"))
                .andExpect(status().isBadRequest());
        mvc.perform(toggle(admin, "JP", true, 0)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(0));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM operation_audit_logs", Long.class)).isZero();
        long version = shipping(admin, 0, 3000);
        mvc.perform(toggle(admin, "JP", false, version - 1)).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM operation_audit_logs", Long.class)).isEqualTo(1);
    }

    @Test
    void concurrentCountryChangesAllowOnlyOneWriterAndOneAuditForTheExpectedVersion() throws Exception {
        String one = admin(), two = admin();
        long version = shipping(one, 0, 3000);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> { start.await(); return mvc.perform(toggle(one, "JP", false, version)).andReturn().getResponse().getStatus(); });
            var second = pool.submit(() -> { start.await(); return mvc.perform(toggle(two, "US", false, version)).andReturn().getResponse().getStatus(); });
            start.countDown();
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM project_shipping_policies", Long.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM operation_audit_logs", Long.class)).isEqualTo(2);
    }

    @Test
    void feeAndCountryChangesShareOneVersionAndNeverLoseEachOthersUpdates() throws Exception {
        String one = admin(), two = admin();
        long version = shipping(one, 0, 3000);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> { start.await(); return mvc.perform(toggle(one, "JP", false, version)).andReturn().getResponse().getStatus(); });
            var second = pool.submit(() -> { start.await(); return mvc.perform(shippingRequest(two, version, 1800)).andReturn().getResponse().getStatus(); });
            start.countDown();
            assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(jdbc.queryForObject("SELECT MAX(policy_version) FROM project_shipping_policies", Long.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM operation_audit_logs", Long.class)).isEqualTo(2);
    }

    @Test
    void registrationRequiresCurrentEnabledPolicyAndExistingIdempotentReplaySurvivesDisabling() throws Exception {
        String admin = admin();
        long version = shipping(admin, 0, 3000);
        String artist = artist();
        var body = registrationBody(upload(artist));
        body.put("expectedOperationPolicyVersion", version - 1);
        mvc.perform(register(artist, body)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPERATION409_51"))
                .andExpect(jsonPath("$.data.currentVersion").value(version));
        body.put("expectedOperationPolicyVersion", version);
        long projectId = json.readTree(mvc.perform(register(artist, body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).at("/data/projectId").asLong();
        mvc.perform(toggle(admin, "JP", false, version)).andExpect(status().isOk());
        mvc.perform(register(artist, body)).andExpect(status().isCreated()).andExpect(jsonPath("$.data.projectId").value(projectId));
        body.remove("expectedOperationPolicyVersion");
        mvc.perform(post(PROJECTS).header("Authorization", artist).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT operation_policy_version FROM projects WHERE id = ?", Long.class, projectId)).isEqualTo(version);
    }

    @Test
    void concurrentRegistrationAndCountryDisableHaveAConsistentSnapshotOrder() throws Exception {
        String admin = admin();
        long version = shipping(admin, 0, 3000);
        String artist = artist();
        var body = registrationBody(upload(artist));
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var registration = pool.submit(() -> {
                start.await();
                return mvc.perform(register(artist, body)).andReturn().getResponse();
            });
            var disable = pool.submit(() -> {
                start.await();
                return mvc.perform(toggle(admin, "JP", false, version)).andReturn().getResponse().getStatus();
            });
            start.countDown();
            var response = registration.get(20, TimeUnit.SECONDS);
            assertThat(disable.get(20, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(response.getStatus()).isIn(201, 400);
            if (response.getStatus() == 201) {
                var data = json.readTree(response.getContentAsString()).path("data");
                assertThat(data.path("operationPolicyVersion").asLong()).isEqualTo(version);
                assertThat(destinations.findByProjectIdAndCountryCode(data.path("projectId").asLong(), "JP")
                        .orElseThrow().getSortedShippingTiers().getFirst().feePerUnit()).isEqualTo(3000);
            }
        }
        mvc.perform(get("/api/v1/countries")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registrationPolicy.version").value(version + 1))
                .andExpect(jsonPath("$.data.countries[0].shippingSupported").value(false));
    }

    @Test
    void expectedShippingDateIsOptionalFollowsThePaymentDeadlineAndSetsTheSafePaymentDeadline() throws Exception {
        shipping(admin(), 0, 3000);
        String artist = artist();
        var body = registrationBody(upload(artist));
        var fundingEnd = LocalDate.now().plusDays(30);
        // 생략한 요청의 비교용 JSON 에는 새 필드가 없어야 이전에 저장한 Idempotency-Key 재전송이 계속 통한다.
        assertThat(json.writeValueAsString(json.convertValue(body, ProjectRegistration.class))).doesNotContain("expectedShippingDate");
        long without = registered(register(artist, body));
        assertThat(jdbc.queryForObject("SELECT expected_shipping_date FROM projects WHERE id = ?", LocalDate.class, without)).isNull();
        assertThat(registered(register(artist, body))).isEqualTo(without);
        body.put("expectedShippingDate", fundingEnd.plusDays(40).toString());
        mvc.perform(register(artist, body)).andExpect(status().isConflict());

        // 기본 결제 마감은 모집 마감일 23:59:59 + 48시간. 한국 날짜로 그날까지의 발송일은 받지 않는다.
        var paymentEnd = fundingEnd.atTime(23, 59, 59).plusHours(48).atZone(ZoneId.systemDefault())
                .withZoneSameInstant(ZoneId.of("Asia/Seoul")).toLocalDate();
        for (String invalid : List.of(fundingEnd.toString(), paymentEnd.toString(), "+10000-01-01", "2027/01/01")) {
            body.put("expectedShippingDate", invalid);
            mvc.perform(register(artist, body, UUID.randomUUID().toString())).andExpect(status().isBadRequest());
        }
        var shippingDate = paymentEnd.plusDays(1);
        body.put("expectedShippingDate", shippingDate.toString());
        long project = registered(register(artist, body, "with-shipping-date"));
        assertThat(jdbc.queryForObject("SELECT expected_shipping_date FROM projects WHERE id = ?", LocalDate.class, project))
                .isEqualTo(shippingDate);
        assertThat(registered(register(artist, body, "with-shipping-date"))).isEqualTo(project);

        // 직접 정한 결제 마감이 있으면 그 날짜가 기준이다.
        body.put("paymentDeadline", fundingEnd.plusDays(10).atTime(12, 0).toString());
        body.put("expectedShippingDate", fundingEnd.plusDays(10).toString());
        mvc.perform(register(artist, body, UUID.randomUUID().toString())).andExpect(status().isBadRequest());
        body.put("expectedShippingDate", fundingEnd.plusDays(11).toString());
        registered(register(artist, body, UUID.randomUUID().toString()));

        Member fan = saveMember(MemberType.FAN);
        long ticket = ticketWithPayment(project, fan, "JP", 1, "PAYMENT_PENDING", "WAITING");
        jdbc.update("UPDATE participations SET payment_method_type = 'USDC' WHERE id = ?", ticket);
        jdbc.update("UPDATE payments SET payment_method_type = 'USDC' WHERE participation_id = ?", ticket);
        var screen = json.readTree(mvc.perform(get("/api/v1/participations/{id}/payment", ticket).header("Authorization", bearer(fan)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
        assertThat(OffsetDateTime.parse(screen.path("shipDeadline").asText()))
                .isEqualTo(shippingDate.atTime(23, 59, 59).atOffset(ZoneOffset.ofHours(9)));
        assertThat(screen.path("artistWalletAddress").isNull()).isTrue();
    }

    @Test
    void revokedAdminCannotChangeASettingAndFailedRequestsLeaveNoHistory() throws Exception {
        Member actor = saveMember(MemberType.FAN);
        ReflectionTestUtils.setField(actor, "role", MemberRole.ADMIN);
        members.saveAndFlush(actor);
        String revoked = bearer(actor);
        bearer(actor);
        mvc.perform(toggle(revoked, "JP", false, 0)).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM project_shipping_policies", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM operation_audit_logs", Long.class)).isZero();
    }

    @Test
    void operationReadUsesImplementedPaymentWindowsAndDoesNotInventFeesTaxesOrSettlementPolicy() throws Exception {
        String admin = admin();
        shipping(admin, 0, 3000);
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM operation_audit_logs", Long.class);
        mvc.perform(get(SETTINGS).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentPolicy.paymentWindowHours").value(24))
                .andExpect(jsonPath("$.data.paymentPolicy.projectPaymentWindowHours").value(48))
                .andExpect(jsonPath("$.data.paymentPolicy.feeRate").value(0.1))
                .andExpect(jsonPath("$.data.paymentPolicy.retryIntervalHours").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.paymentPolicy.cardSettlementWithinDays").value(3))
                .andExpect(jsonPath("$.data.paymentPolicy.network").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.shipping[0].domesticShippingFee").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.shipping[0].dutiesTaxRate").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.countries[2].displayCurrency").value("PHP"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM operation_audit_logs", Long.class)).isEqualTo(before);
        mvc.perform(get(SETTINGS)).andExpect(status().isUnauthorized());
        mvc.perform(get(SETTINGS).header("Authorization", bearer(saveMember(MemberType.FAN)))).andExpect(status().isForbidden());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.OperationPaymentPolicy.properties.projectPaymentWindowHours").exists());
    }

    @Test
    void openApiDocumentsRestrictedToggleAndRegistrationVersion() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + SETTINGS + "/countries/{countryCode}'].patch.responses['409']").exists())
                .andExpect(jsonPath("$.components.schemas.CountrySupportUpdate.properties.enabled").exists())
                .andExpect(jsonPath("$.components.schemas.ProjectRegistration.properties.expectedOperationPolicyVersion").exists());
    }

    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder toggle(String auth, String code, boolean enabled, long version) throws Exception {
        var req = patch(SETTINGS + "/countries/{countryCode}", code).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("enabled", enabled, "expectedVersion", version)));
        return auth == null ? req : req.header("Authorization", auth);
    }
    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder shippingRequest(String auth, long version, int fee) throws Exception {
        return patch(SETTINGS + "/shipping").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("expectedVersion", version, "countries", List.of(Map.of(
                        "countryCode", "JP", "tiers", List.of(Map.of("fromQuantity", 1, "feePerUnit", fee)))))));
    }
    long shipping(String admin, long version, int fee) throws Exception {
        mvc.perform(shippingRequest(admin, version, fee)).andExpect(status().isOk()); return version + 1;
    }
    String admin() {
        Member member = saveMember(MemberType.FAN);
        ReflectionTestUtils.setField(member, "role", MemberRole.ADMIN);
        return bearer(members.saveAndFlush(member));
    }
    String artist() {
        Member member = saveMember(MemberType.ARTIST);
        ReflectionTestUtils.setField(member, "artistStatus", ArtistStatus.APPROVED);
        members.saveAndFlush(member);
        jdbc.update("INSERT INTO artists(member_id,artist_name,is_verified,follower_count,created_at,updated_at) VALUES(?,?,true,0,?,?)",
                member.getId(), member.getNickname(), CREATED_AT, CREATED_AT);
        return bearer(member);
    }
    long upload(String token) throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return json.readTree(mvc.perform(multipart("/api/v1/files")
                .file(new MockMultipartFile("file", "test.png", "image/png", bytes.toByteArray()))
                .param("purpose", "PROJECT_IMAGE").header("Authorization", token)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).at("/data/fileId").asLong();
    }
    Map<String, Object> registrationBody(long image) {
        return new HashMap<>(Map.of("title", "격리 운영 테스트", "goodsType", "KEYRING", "imageFileIds", List.of(image),
                "unitPrice", 12000, "goalAmount", 360000, "fundingEndDate", LocalDate.now().plusDays(30).toString(),
                "shipCountryCodes", List.of("JP"), "goodsInfo", Map.of("size", "5cm", "material", "종이", "composition", "키링"),
                "kStory", "격리 이야기"));
    }
    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder register(String artist, Map<String, Object> body) throws Exception {
        return register(artist, body, "common-registration");
    }
    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder register(String artist, Map<String, Object> body, String key) throws Exception {
        return post(PROJECTS).header("Authorization", artist).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }
    long registered(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
        return json.readTree(mvc.perform(request).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
                .at("/data/projectId").asLong();
    }
}
