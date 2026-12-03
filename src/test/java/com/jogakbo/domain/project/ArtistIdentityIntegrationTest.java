package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.artist.service.PortOneIdentityClient;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Notion 요청 (1) #11-3 작가 인증 이름. 포트원 조회만 대역이며 실제 본인인증은 검증하지 않는다. */
@TestPropertySource(properties = {
        "app.payout-account.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.portone.store-id=store-fixture", "app.portone.api-secret=api-fixture",
        "app.portone.identity-channel-key=channel-identity-fixture",
        "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:artist_identity;MODE=MySQL;DB_CLOSE_DELAY=-1}"})
class ArtistIdentityIntegrationTest extends ReportTestSupport {
    static final String STATUS = "/api/v1/artists/me/identity-verification";
    static final String START = "/api/v1/artists/me/identity-verifications";
    static final String COMPLETE = START + "/{id}/complete";

    @MockitoSpyBean PortOneIdentityClient portOne;

    @Test
    void storesOnlyTheNameThatPortOneVerifiedAndShowsItToTheOwner() throws Exception {
        String token = owner(saveProject("RECRUITING", 0));
        mvc.perform(get(STATUS).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available").value(true)).andExpect(jsonPath("$.data.verified").value(false))
                .andExpect(jsonPath("$.data.verifiedName").isEmpty());
        var request = start(token);
        String id = request.get("identityVerificationId").asText();
        assertThat(id).matches("[A-Za-z0-9]{1,40}");
        assertThat(request.get("storeId").asText()).isEqualTo("store-fixture");
        assertThat(request.get("channelKey").asText()).isEqualTo("channel-identity-fixture");
        assertThat(start(token).get("identityVerificationId").asText()).isEqualTo(id);

        doReturn(Optional.empty()).when(portOne).lookup(anyString());
        complete(token, id, 409, "ARTIST409_60");
        answer(result("READY", id, "channel-identity-fixture", "LIVE", ""));
        complete(token, id, 409, "ARTIST409_60");
        for (var rejected : List.of(
                result("VERIFIED", id, "other-channel", "LIVE", "홍길동"),
                result("VERIFIED", id, "channel-identity-fixture", "TEST", "홍길동"),
                result("VERIFIED", "ivsomeoneelse", "channel-identity-fixture", "LIVE", "홍길동"),
                result("VERIFIED", id, "channel-identity-fixture", "LIVE", " "),
                result("UNKNOWN", id, "channel-identity-fixture", "LIVE", "홍길동"))) {
            answer(rejected);
            complete(token, id, 409, "ARTIST409_62");
        }

        answer(result("VERIFIED", id, "channel-identity-fixture", "LIVE", "홍길동"));
        mvc.perform(post(COMPLETE, id).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verified").value(true)).andExpect(jsonPath("$.data.verifiedName").value("홍길동"))
                .andExpect(jsonPath("$.data.verificationId").value(id)).andExpect(jsonPath("$.data.pendingVerificationId").isEmpty());
        assertThat(sqlString("select name_ciphertext from artist_identity_verifications where verified_id=?", id))
                .doesNotContain("홍길동");
        clearInvocations(portOne);
        mvc.perform(post(COMPLETE, id).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verifiedName").value("홍길동"));
        verify(portOne, never()).lookup(anyString());

        String other = owner(saveProject("RECRUITING", 0));
        mvc.perform(get(STATUS).header("Authorization", other)).andExpect(jsonPath("$.data.verified").value(false));
        complete(other, id, 404, "ARTIST404_60");
        mvc.perform(get(STATUS).header("Authorization", bearer(saveMember(MemberType.FAN)))).andExpect(status().isForbidden());
        mvc.perform(post(START).header("Authorization", bearer(saveMember(MemberType.FAN)))).andExpect(status().isForbidden());
        mvc.perform(get(STATUS)).andExpect(status().isUnauthorized());
        mvc.perform(post(COMPLETE, id)).andExpect(status().isUnauthorized());
    }

    @Test
    void failedOrExpiredRequestsAreDiscardedAndAReverificationKeepsTheOldNameUntilItSucceeds() throws Exception {
        String token = owner(saveProject("RECRUITING", 0));
        String failed = start(token).get("identityVerificationId").asText();
        answer(result("FAILED", failed, "channel-identity-fixture", "LIVE", ""));
        complete(token, failed, 409, "ARTIST409_61");
        complete(token, failed, 404, "ARTIST404_60");

        String expired = start(token).get("identityVerificationId").asText();
        assertThat(expired).isNotEqualTo(failed);
        jdbc.update("update artist_identity_verifications set pending_expires_at=? where pending_id=?",
                LocalDateTime.now().minusDays(2), expired);
        clearInvocations(portOne);
        complete(token, expired, 409, "ARTIST409_61");
        verify(portOne, never()).lookup(anyString());
        assertThat(jdbc.queryForObject("select count(*) from artist_identity_verifications where pending_id=?",
                Long.class, expired)).isZero();

        String first = start(token).get("identityVerificationId").asText();
        answer(result("VERIFIED", first, "channel-identity-fixture", "LIVE", "처음 이름"));
        complete(token, first, 200, "SUCCESS");
        String second = start(token).get("identityVerificationId").asText();
        assertThat(second).isNotEqualTo(first);
        answer(result("FAILED", second, "channel-identity-fixture", "LIVE", ""));
        complete(token, second, 409, "ARTIST409_61");
        mvc.perform(get(STATUS).header("Authorization", token)).andExpect(jsonPath("$.data.verifiedName").value("처음 이름"))
                .andExpect(jsonPath("$.data.pendingVerificationId").isEmpty());
    }

    @Test
    void concurrentStartsAndCompletionsKeepOneRecord() throws Exception {
        long p = saveProject("RECRUITING", 0);
        String token = owner(p);
        var pool = Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<String> starting = () -> start(token).get("identityVerificationId").asText();
            var ids = pool.invokeAll(List.of(starting, starting));
            String id = ids.get(0).get(20, TimeUnit.SECONDS);
            assertThat(ids.get(1).get(20, TimeUnit.SECONDS)).isEqualTo(id);
            answer(result("VERIFIED", id, "channel-identity-fixture", "LIVE", "동시 요청"));
            java.util.concurrent.Callable<Integer> completing =
                    () -> mvc.perform(post(COMPLETE, id).header("Authorization", token)).andReturn().getResponse().getStatus();
            for (var code : pool.invokeAll(List.of(completing, completing))) {
                assertThat(code.get(20, TimeUnit.SECONDS)).isEqualTo(200);
            }
            assertThat(jdbc.queryForObject("select count(*) from artist_identity_verifications where verified_id=?",
                    Long.class, id)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void cannotStartWithoutServerSettings() throws Exception {
        String token = owner(saveProject("RECRUITING", 0));
        doReturn(false).when(portOne).configured();
        mvc.perform(get(STATUS).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.available").value(false));
        mvc.perform(post(START).header("Authorization", token)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ARTIST503_60"));
    }

    private JsonNode start(String token) throws Exception {
        return data(mvc.perform(post(START).header("Authorization", token)).andExpect(status().isOk()).andReturn());
    }

    private void complete(String token, String id, int expected, String code) throws Exception {
        mvc.perform(post(COMPLETE, id).header("Authorization", token))
                .andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(code));
    }

    private JsonNode result(String status, String id, String channelKey, String channelType, String name) {
        return json.valueToTree(Map.of("status", status, "id", id,
                "channel", Map.of("key", channelKey, "type", channelType),
                "verifiedCustomer", Map.of("name", name)));
    }

    private void answer(JsonNode result) {
        doReturn(Optional.of(result)).when(portOne).lookup(anyString());
    }
}
