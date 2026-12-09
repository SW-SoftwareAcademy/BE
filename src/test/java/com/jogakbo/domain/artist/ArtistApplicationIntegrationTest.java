package com.jogakbo.domain.artist;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.artist.service.ArtistNames;
import com.jogakbo.domain.auth.entity.EmailVerification;
import com.jogakbo.domain.auth.entity.GoogleSignupToken;
import com.jogakbo.domain.auth.repository.EmailVerificationRepository;
import com.jogakbo.domain.auth.repository.GoogleSignupTokenRepository;
import com.jogakbo.domain.auth.service.SecretTokens;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import com.jogakbo.domain.terms.entity.PublishedTerms;
import com.jogakbo.domain.terms.repository.MemberAgreementRepository;
import com.jogakbo.domain.terms.repository.PublishedTermsRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=${ARTIST_TEST_DB_URL:jdbc:h2:mem:artist_applications;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${ARTIST_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${ARTIST_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=${ARTIST_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${ARTIST_TEST_DDL_AUTO:create-drop}",
        "app.auth.artist-terms-ids=ARTIST_A,ARTIST_B,ARTIST_C,ARTIST_D",
        "app.auth.password-reset-link-base-url=https://test.example.com/reset",
        "app.jwt.secret=test-jwt-secret-key-with-at-least-32-characters"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class ArtistApplicationIntegrationTest {
    private static final String APPLICATIONS = "/api/v1/artist-applications";
    private static final String MINE = APPLICATIONS + "/me";
    private static final String REVIEW = "/api/v1/admin/artist-applications";
    private static final String CHANGES = "/api/v1/admin/artist-change-requests";
    private static final List<String> TERM_IDS = List.of("ARTIST_A", "ARTIST_B", "ARTIST_C", "ARTIST_D");

    @TempDir static Path uploads;

    @DynamicPropertySource
    static void configureStorage(DynamicPropertyRegistry properties) {
        properties.add("app.files.storage-directory", () -> uploads.toString());
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;
    @Autowired PublishedTermsRepository published;
    @Autowired MemberAgreementRepository agreements;
    @Autowired JdbcTemplate jdbc;
    @Autowired EmailVerificationRepository emailVerifications;
    @Autowired GoogleSignupTokenRepository googleSignupTokens;
    @MockitoSpyBean ArtistNames artistNames;

    @BeforeEach
    void publishArtistTerms() {
        published.saveAll(TERM_IDS.stream()
                .map(id -> PublishedTerms.publish(id, id, true, false, null)).toList());
    }

    @Test
    void acceptsApplicationsAndKeepsFileAccessPrivate() throws Exception {
        Member fan = member(MemberType.FAN);
        String owner = bearer(fan);
        String other = bearer(member(MemberType.FAN));
        mvc.perform(get(MINE).header("Authorization", owner))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("APPLICATION404_01"));

        long fileId = uploadPortfolio(owner);
        mvc.perform(apply(other, application("타인작가", null, List.of(fileId))))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("FILE404_01"));
        mvc.perform(apply(owner, application("새   작가", null, List.of(fileId))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.appliedAt").isNotEmpty());
        assertThat(members.findById(fan.getId()).orElseThrow().getArtistStatus()).isEqualTo(ArtistStatus.PENDING);
        assertThat(agreements.findByMemberIdAndTermsIdIn(fan.getId(), TERM_IDS)).hasSize(4);

        var result = mvc.perform(get(MINE).header("Authorization", owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.artistName").value("새 작가"))
                .andExpect(jsonPath("$.data.portfolioFiles[0].fileId").value(fileId))
                .andReturn();
        String url = json.readTree(result.getResponse().getContentAsString()).at("/data/portfolioFiles/0/url").asText();
        String path = URI.create(url).getPath();
        mvc.perform(get(path).header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_PDF));
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(apply(owner, application("다른 작가", "https://example.test/fan", List.of())))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPLICATION409_01"));
    }

    @Test
    void enforcesTermsAndAllowsARejectedArtistToReapply() throws Exception {
        Member artist = member(MemberType.ARTIST);
        String token = bearer(artist);
        var body = application(artist.getNickname(), "https://example.test/works", List.of());
        var wrongTerms = new java.util.HashMap<>(body);
        wrongTerms.put("agreements", TERM_IDS.stream()
                .map(id -> Map.of("termsId", id, "agreed", !id.equals("ARTIST_A"))).toList());
        mvc.perform(apply(token, wrongTerms))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH400_07"));
        mvc.perform(apply(token, application(artist.getNickname(), null, List.of())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("APPLICATION400_01"));
        mvc.perform(apply(token, body)).andExpect(status().isCreated());
        jdbc.update("""
                UPDATE artist_requests SET status = 'REJECTED', rejection_title = '반려', rejection_description = '보완 필요'
                WHERE member_id = ?
                """, artist.getId());
        mvc.perform(get(MINE).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.rejection.title").value("반려"));
        mvc.perform(apply(token, body)).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM artist_requests WHERE member_id = ?", Long.class, artist.getId()))
                .isEqualTo(2);
        assertThat(agreements.findByMemberIdAndTermsIdIn(artist.getId(), TERM_IDS)).hasSize(4);
    }

    @Test
    void serializesConcurrentApplicationsForTheSameMember() throws Exception {
        String token = bearer(member(MemberType.FAN));
        var body = application("동시 신청", "https://example.test/works", List.of());
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var calls = List.of(1, 2).stream().map(index -> pool.submit(() -> {
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                return mvc.perform(apply(token, body)).andReturn().getResponse().getStatus();
            })).toList();
            start.countDown();
            assertThat(List.of(calls.get(0).get(30, TimeUnit.SECONDS), calls.get(1).get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        }
    }

    @Test
    void listsApplicationsAndRestrictsSignedPdfPreviewsToTheReviewingAdmin() throws Exception {
        Member owner = member(MemberType.FAN);
        String fan = bearer(owner);
        String admin = adminToken();
        long fileId = uploadPortfolio(fan, 2);
        long applicationId = applicationId(fan, application("심사 작가", "https://example.test/works", List.of(fileId)));
        mvc.perform(get(REVIEW).header("Authorization", fan)).andExpect(status().isForbidden());
        mvc.perform(get(REVIEW).header("Authorization", admin).param("keyword", owner.getEmail().toUpperCase(java.util.Locale.ROOT))
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].applicationId").value(applicationId))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1))
                .andExpect(jsonPath("$.data.counts.PENDING").value(1))
                .andExpect(jsonPath("$.data.counts.APPROVED").value(0));

        var result = mvc.perform(get(REVIEW + "/{id}", applicationId).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(owner.getEmail()))
                .andExpect(jsonPath("$.data.version").value(0))
                .andExpect(jsonPath("$.data.portfolioFileCount").value(1))
                .andExpect(jsonPath("$.data.portfolioPageCount").value(2)).andReturn();
        var detail = json.readTree(result.getResponse().getContentAsString()).path("data");
        URI pdf = URI.create(detail.at("/portfolioFiles/0/viewUrl").asText());
        URI preview = URI.create(detail.at("/portfolioPreviewPages/0/imageUrl").asText());
        mvc.perform(get(pdf).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_PDF));
        mvc.perform(get(preview).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));
        mvc.perform(get(preview)).andExpect(status().isUnauthorized());
        mvc.perform(get(preview).header("Authorization", fan)).andExpect(status().isForbidden());
        mvc.perform(get(preview).header("Authorization", adminToken())).andExpect(status().isNotFound());
        mvc.perform(get(URI.create(preview.toString().replace("page=1", "page=2"))).header("Authorization", admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void approvalOpensArtistAccessAndKeepsTheFansPurchasingIdentity() throws Exception {
        Member owner = member(MemberType.FAN);
        String fan = bearer(owner);
        String admin = adminToken();
        String publicName = "승인" + owner.getNickname();
        long id = applicationId(fan, application(publicName, "https://example.test/portfolio", List.of()));
        mvc.perform(get("/api/v1/members/me").header("Authorization", fan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.artistApplication.status").value("PENDING"));
        mvc.perform(decide(fan, id, "APPROVED", 0, Map.of())).andExpect(status().isForbidden());
        mvc.perform(decide(admin, id, "APPROVED", 9, Map.of()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPLICATION409_50"));
        var result = mvc.perform(decide(admin, id, "APPROVED", 0, Map.of())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED")).andReturn();
        long artistId = json.readTree(result.getResponse().getContentAsString()).at("/data/artistId").asLong();
        mvc.perform(get("/api/v1/members/me").header("Authorization", fan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberType").value("FAN"))
                .andExpect(jsonPath("$.data.nickname").value(owner.getNickname()))
                .andExpect(jsonPath("$.data.artistId").value(artistId))
                .andExpect(jsonPath("$.data.artistApplication.status").value("APPROVED"));
        mvc.perform(get("/api/v1/artists/{id}", artistId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(publicName));
        mvc.perform(get("/api/v1/auth/check-name").param("memberType", "ARTIST").param("name", publicName))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(false));
        mvc.perform(decide(admin, id, "APPROVED", 0, Map.of())).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/notifications").header("Authorization", fan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unreadCount").value(1))
                .andExpect(jsonPath("$.data.content[0].target.id").value(id));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM operation_audit_logs WHERE category='APPLICATION' AND target_id=?", Long.class, id)).isEqualTo(1);
        mvc.perform(get("/api/v1/admin/audit-logs").header("Authorization", admin).param("category", "APPLICATION").param("keyword", publicName))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].targetId").value(id));
        assertThat(jdbc.queryForObject("SELECT reviewed_by FROM artist_requests WHERE id = ?", Long.class, id)).isPositive();
    }

    @Test
    void rejectsFileOnlyApprovalAndNotifiesAnArtistWhenRejected() throws Exception {
        String artist = bearer(member(MemberType.ARTIST));
        String admin = adminToken();
        long fileId = uploadPortfolio(artist);
        long id = applicationId(artist, application("재신청 작가", null, List.of(fileId)));
        mvc.perform(decide(admin, id, "APPROVED", 0, Map.of())).andExpect(status().isBadRequest());
        mvc.perform(decide(admin, id, "REJECTED", 0, Map.of("reasonCode", "OTHER")))
                .andExpect(status().isBadRequest());
        mvc.perform(decide(admin, id, "REJECTED", 0, Map.of("reasonCode", "OTHER", "description", "사이트 링크를 제출해 주세요.")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REJECTED"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM operation_audit_logs WHERE category='APPLICATION' AND target_id=? AND action_type='REJECTED'", Long.class, id)).isEqualTo(1);
        mvc.perform(get(MINE).header("Authorization", artist)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rejection.description").value("사이트 링크를 제출해 주세요."));
        mvc.perform(get("/api/v1/notifications").header("Authorization", artist)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].type").value("ARTIST_APPLICATION_RESULT"));
        mvc.perform(apply(artist, application("재신청 작가", "https://example.test/portfolio", List.of(fileId))))
                .andExpect(status().isCreated());
    }

    @Test
    void savesProfileFieldsWhileKeepingTheRequestedNamePrivateUntilApproval() throws Exception {
        Member member = member(MemberType.FAN);
        String fan = bearer(member);
        String admin = adminToken();
        mvc.perform(edit(fan, Map.of("expectedVersion", 0, "introduction", "미승인")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ARTIST403_50"));
        String originalName = "원래" + member.getNickname();
        long id = applicationId(fan, application(originalName, "https://example.test/portfolio", List.of()));
        var approved = mvc.perform(decide(admin, id, "APPROVED", 0, Map.of())).andExpect(status().isOk()).andReturn();
        long artistId = json.readTree(approved.getResponse().getContentAsString()).at("/data/artistId").asLong();
        var edit = mvc.perform(edit(fan, Map.of("expectedVersion", 0, "artistName", "다음 활동명", "romanizedName", "new-name",
                        "introduction", "새 소개", "genres", List.of("K_TRADITIONAL"),
                        "channels", Map.of("discord", Map.of("url", "https://discord.gg/test")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(originalName))
                .andExpect(jsonPath("$.data.pendingChangeRequest.requestedArtistName").value("다음 활동명"))
                .andReturn();
        var data = json.readTree(edit.getResponse().getContentAsString()).path("data");
        long version = data.path("version").asLong();
        long requestId = data.at("/pendingChangeRequest/requestId").asLong();
        mvc.perform(get("/api/v1/artists/{id}", artistId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(originalName))
                .andExpect(jsonPath("$.data.romanizedName").isEmpty())
                .andExpect(jsonPath("$.data.introduction").value("새 소개"))
                .andExpect(jsonPath("$.data.genres[0]").value("KOREAN_TRADITIONAL"))
                .andExpect(jsonPath("$.data.channels.discord.url").value("https://discord.gg/test"));
        mvc.perform(edit(fan, Map.of("expectedVersion", 0, "introduction", "오래된 수정")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ARTIST409_50"));
        mvc.perform(edit(fan, Map.of("expectedVersion", version, "artistName", "다른 활동명")))
                .andExpect(status().isConflict());
        jdbc.update("UPDATE artist_requests SET status = 'APPROVED', reviewed_at = CURRENT_TIMESTAMP WHERE id = ?", requestId);
        mvc.perform(edit(fan, Map.of("expectedVersion", version, "artistName", "다른 활동명")))
                .andExpect(status().isConflict());
        mvc.perform(edit(fan, Map.of("expectedVersion", version, "romanizedName", "edited-pronunciation")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.romanizedName").value("edited-pronunciation"));
    }

    @Test
    void reviewsNameChangesAndPublishesTheNameOnlyAfterAValidApproval() throws Exception {
        Member member = member(MemberType.FAN);
        String fan = bearer(member);
        String admin = adminToken();
        String original = "기존" + member.getNickname();
        String updated = "변경" + member.getNickname();
        long artistId = approveProfile(fan, admin, original);
        var requested = mvc.perform(edit(fan, Map.of("expectedVersion", 0, "artistName", updated,
                        "romanizedName", "changed-name")))
                .andExpect(status().isOk()).andReturn();
        long requestId = json.readTree(requested.getResponse().getContentAsString()).at("/data/pendingChangeRequest/requestId").asLong();
        mvc.perform(get(CHANGES).header("Authorization", fan)).andExpect(status().isForbidden());
        mvc.perform(get(CHANGES).header("Authorization", admin).param("keyword", original).param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].requestId").value(requestId))
                .andExpect(jsonPath("$.data.content[0].beforeValue").value(original))
                .andExpect(jsonPath("$.data.counts.PENDING").value(1))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));
        mvc.perform(get(CHANGES + "/{id}", requestId).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.before.artistName").value(original))
                .andExpect(jsonPath("$.data.after.artistName").value(updated))
                .andExpect(jsonPath("$.data.after.romanizedName").value("changed-name"));
        mvc.perform(changeDecision(admin, requestId, Map.of("decision", "APPROVED", "expectedVersion", 2)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPLICATION409_50"));

        var payload = Map.<String, Object>of("decision", "APPROVED", "expectedVersion", 0);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var calls = List.of(1, 2).stream().map(index -> pool.submit(() -> {
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                return mvc.perform(changeDecision(admin, requestId, payload)).andReturn().getResponse().getStatus();
            })).toList();
            start.countDown();
            assertThat(List.of(calls.get(0).get(30, TimeUnit.SECONDS), calls.get(1).get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        var published = mvc.perform(get("/api/v1/artists/{id}", artistId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(updated))
                .andExpect(jsonPath("$.data.romanizedName").value("changed-name")).andReturn();
        long version = json.readTree(published.getResponse().getContentAsString()).at("/data/version").asLong();
        mvc.perform(edit(fan, Map.of("expectedVersion", version, "artistName", original)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ARTIST409_50"));
        mvc.perform(get("/api/v1/members/me").header("Authorization", fan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value(member.getNickname()));
        mvc.perform(get(CHANGES + "/{id}", requestId).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.lastApprovedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.nextChangeAvailableAt").isNotEmpty());
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM notifications WHERE notification_type = 'ARTIST_CHANGE_RESULT' AND member_id = ?
                """, Long.class, member.getId())).isOne();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void keepsPendingNameReviewConsistentAfterAnImmediateRomanizedNameEdit(boolean hasProposedRomanizedName) throws Exception {
        Member member = member(MemberType.FAN);
        String fan = bearer(member);
        String admin = adminToken();
        String original = "원래" + member.getNickname();
        String updated = "새로" + member.getNickname();
        long artistId = approveProfile(fan, admin, original);
        mvc.perform(edit(fan, Map.of("expectedVersion", 0, "romanizedName", "published-before")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1));
        var nameUpdate = new java.util.HashMap<String, Object>(Map.of("expectedVersion", 1, "artistName", updated));
        if (hasProposedRomanizedName) nameUpdate.put("romanizedName", "submitted-together");
        var queued = mvc.perform(edit(fan, nameUpdate)).andExpect(status().isOk()).andReturn();
        long requestId = json.readTree(queued.getResponse().getContentAsString()).at("/data/pendingChangeRequest/requestId").asLong();

        mvc.perform(edit(fan, Map.of("expectedVersion", 1, "romanizedName", "published-after")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.romanizedName").value("published-after"))
                .andExpect(jsonPath("$.data.version").value(2));
        mvc.perform(edit(fan, Map.of("expectedVersion", 1, "introduction", "stale")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ARTIST409_50"));
        mvc.perform(changeDecision(admin, requestId, Map.of("decision", "APPROVED", "expectedVersion", 0)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPLICATION409_50"));

        String expected = hasProposedRomanizedName ? "submitted-together" : "published-after";
        mvc.perform(get(CHANGES + "/{id}", requestId).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.before.romanizedName").value("published-after"))
                .andExpect(jsonPath("$.data.after.romanizedName").value(expected));
        mvc.perform(changeDecision(admin, requestId, Map.of("decision", "APPROVED", "expectedVersion", 1)))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM operation_audit_logs WHERE category='CHANGE_REQUEST' AND target_id=?", Long.class, requestId)).isEqualTo(1);
        mvc.perform(get("/api/v1/artists/{id}", artistId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(updated))
                .andExpect(jsonPath("$.data.romanizedName").value(expected));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void serializesSignupAgainstApprovalOfTheSameNormalizedArtistName(boolean googleAndNameChange) throws Exception {
        Member member = member(MemberType.FAN);
        String name = "N" + UUID.randomUUID().toString().substring(0, 4) + " Art";
        String fan = bearer(member);
        String admin = adminToken();
        MockHttpServletRequestBuilder approval;
        if (googleAndNameChange) {
            approveProfile(fan, admin, member.getNickname());
            var queued = mvc.perform(edit(fan, Map.of("expectedVersion", 0, "artistName", name)))
                    .andExpect(status().isOk()).andReturn();
            long id = json.readTree(queued.getResponse().getContentAsString()).at("/data/pendingChangeRequest/requestId").asLong();
            approval = changeDecision(admin, id, Map.of("decision", "APPROVED", "expectedVersion", 0));
        } else {
            long id = applicationId(fan, application(name, "https://example.test/portfolio", List.of()));
            approval = decide(admin, id, "APPROVED", 0, Map.of());
        }
        String signupName = name.toLowerCase(Locale.ROOT).replace(" ", "   ");
        var signup = artistSignup(signupName, googleAndNameChange);

        var approvalCheckedName = new CountDownLatch(1);
        var signupReachedNameCheck = new CountDownLatch(1);
        doAnswer(call -> {
            if (call.getArgument(1) == null) {
                signupReachedNameCheck.countDown();
                return call.callRealMethod();
            }
            call.callRealMethod();
            approvalCheckedName.countDown();
            assertThat(signupReachedNameCheck.await(20, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(AopTestUtils.<ArtistNames>getUltimateTargetObject(artistNames))
                .lockAndRequireAvailable(anyString(), nullable(Long.class));

        try (var pool = Executors.newFixedThreadPool(2)) {
            var approved = pool.submit(() -> mvc.perform(approval).andExpect(status().isOk()).andReturn());
            assertThat(approvalCheckedName.await(20, TimeUnit.SECONDS)).isTrue();
            var rejected = pool.submit(() -> mvc.perform(signup).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("AUTH409_04")).andReturn());
            approved.get(30, TimeUnit.SECONDS);
            rejected.get(30, TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM artists WHERE LOWER(artist_name) = ?", Long.class,
                name.toLowerCase(Locale.ROOT))).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM members WHERE member_type = 'ARTIST' AND name_key = ?",
                Long.class, name.toLowerCase(Locale.ROOT))).isZero();
    }

    private MockHttpServletRequestBuilder artistSignup(String name, boolean google) throws Exception {
        List<String> signupTerms = List.of("SERVICE_TERMS", "PRIVACY", "AGE_OVER14", "MARKETING");
        published.saveAll(signupTerms.stream()
                .map(id -> PublishedTerms.publish(id, id, !id.equals("MARKETING"), false, null)).toList());
        String fixture = UUID.randomUUID().toString();
        String email = fixture + "@example.test";
        var body = new HashMap<String, Object>(Map.of("memberType", "ARTIST", "artistName", name,
                "countryCode", "KR", "agreements", signupTerms.stream()
                        .map(id -> Map.of("termsId", id, "agreed", true)).toList()));
        if (google) {
            googleSignupTokens.save(GoogleSignupToken.create(SecretTokens.hash(fixture), fixture, email));
            body.put("signupToken", fixture);
        } else {
            LocalDateTime now = LocalDateTime.now();
            var proof = EmailVerification.create(email, "unused", now.plusMinutes(5));
            proof.issueProof(SecretTokens.hash(fixture), now);
            emailVerifications.save(proof);
            body.put("email", email);
            body.put("verificationToken", fixture);
            body.put("password", "testPassword1");
            body.put("passwordConfirm", "testPassword1");
        }
        return post(google ? "/api/v1/auth/google/signup" : "/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    @Test
    void reviewsExistingSnsChangesAndRequiresTheVerificationCodeCheck() throws Exception {
        Member member = member(MemberType.FAN);
        String fan = bearer(member);
        String admin = adminToken();
        long artistId = approveProfile(fan, admin, "SNS" + member.getNickname().substring(0, 7));
        long id = addSnsChange(member.getId(), null, "https://example.test/new-social");
        mvc.perform(get(CHANGES + "/{id}", id).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.after.snsUrl").value("https://example.test/new-social"))
                .andExpect(jsonPath("$.data.verificationCode").value("DEMO-CHECK"));
        mvc.perform(changeDecision(admin, id, Map.of("decision", "APPROVED", "expectedVersion", 0)))
                .andExpect(status().isBadRequest());
        mvc.perform(changeDecision(admin, id, Map.of("decision", "APPROVED", "expectedVersion", 0,
                        "snsVerificationChecked", true)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));

        long another = addSnsChange(member.getId(), "https://example.test/new-social", "https://example.test/other");
        mvc.perform(changeDecision(admin, another, Map.of("decision", "REJECTED", "expectedVersion", 0,
                        "rejection", Map.of("description", "본인 계정을 확인할 수 없어요."))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("REJECTED"));
        mvc.perform(get("/api/v1/artists/{id}", artistId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.snsUrl").value("https://example.test/new-social"));
        mvc.perform(get("/api/v1/notifications").header("Authorization", fan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].body").value("본인 계정을 확인할 수 없어요."));
    }

    private long approveProfile(String fan, String admin, String originalName) throws Exception {
        long id = applicationId(fan, application(originalName, "https://example.test/portfolio", List.of()));
        var result = mvc.perform(decide(admin, id, "APPROVED", 0, Map.of())).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).at("/data/artistId").asLong();
    }

    private long addSnsChange(Long memberId, String before, String after) {
        jdbc.update("""
                INSERT INTO artist_requests (member_id, request_type, status, version, before_value, sns_url,
                    verification_code, verification_checked, created_at)
                VALUES (?, 'SNS_CHANGE', 'PENDING', 0, ?, ?, 'DEMO-CHECK', FALSE, CURRENT_TIMESTAMP)
                """, memberId, before, after);
        return jdbc.queryForObject("SELECT MAX(id) FROM artist_requests WHERE member_id = ? AND request_type = 'SNS_CHANGE'",
                Long.class, memberId);
    }

    private MockHttpServletRequestBuilder changeDecision(String token, long id, Map<String, Object> body) throws Exception {
        return post(CHANGES + "/{id}/decision", id).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    private MockHttpServletRequestBuilder edit(String token, Map<String, Object> body) throws Exception {
        return patch("/api/v1/artists/me").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    private MockHttpServletRequestBuilder decide(String token, long applicationId, String decision, long version,
                                                  Map<String, String> rejection) throws Exception {
        var body = new java.util.HashMap<String, Object>();
        body.put("decision", decision);
        body.put("expectedVersion", version);
        if (!rejection.isEmpty()) body.put("rejection", rejection);
        return post(REVIEW + "/{id}/decision", applicationId).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    private static Map<String, Object> application(String name, String portfolioUrl, List<Long> fileIds) {
        var body = new java.util.HashMap<String, Object>();
        body.put("artistName", name);
        body.put("portfolioUrl", portfolioUrl);
        body.put("portfolioFileIds", fileIds);
        body.put("agreements", TERM_IDS.stream().map(id -> Map.of("termsId", id, "agreed", true)).toList());
        return body;
    }

    private MockHttpServletRequestBuilder apply(String token, Map<String, Object> body) throws Exception {
        return post(APPLICATIONS).contentType(MediaType.APPLICATION_JSON).header("Authorization", token)
                .content(json.writeValueAsString(body));
    }

    private long uploadPortfolio(String token) throws Exception {
        return uploadPortfolio(token, 1);
    }

    private long uploadPortfolio(String token, int pages) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var document = new PDDocument()) {
            for (int page = 0; page < pages; page++) document.addPage(new PDPage());
            document.save(bytes);
        }
        var file = new MockMultipartFile("file", "works.pdf", "application/pdf", bytes.toByteArray());
        String body = mvc.perform(multipart("/api/v1/files").file(file).param("purpose", "ARTIST_PORTFOLIO")
                        .header("Authorization", token))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).at("/data/fileId").asLong();
    }

    private long applicationId(String token, Map<String, Object> body) throws Exception {
        String response = mvc.perform(apply(token, body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response).at("/data/applicationId").asLong();
    }

    private String adminToken() {
        Member admin = member(MemberType.FAN);
        ReflectionTestUtils.setField(admin, "role", MemberRole.ADMIN);
        return bearer(members.saveAndFlush(admin));
    }

    private Member member(MemberType type) {
        String name = UUID.randomUUID().toString().substring(0, 8);
        var member = Member.createLocal(name + "@example.test", "unused-password-hash", name, "JP", "ko");
        member.configureSignup(type, null);
        return members.saveAndFlush(member);
    }

    private String bearer(Member member) {
        return "Bearer " + sessions.create(member).accessToken();
    }
}
