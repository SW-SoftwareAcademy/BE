package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProjectStudioIntegrationTest extends ProjectLifecycleTestSupport {
    private static final String SETTINGS = "/api/v1/admin/operation-settings";
    private static final String SURVEYS = "/api/v1/surveys";
    @TempDir static Path uploads;
    private Long responseSurvey;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.files.storage-directory", () -> uploads.toString());
    }

    @AfterEach
    void closeResponseSurvey() {
        if (responseSurvey != null) jdbc.update("UPDATE surveys SET deadline = ? WHERE id = ?",
                LocalDateTime.now().minusDays(1), responseSurvey);
    }

    @Test
    void countsOnlyCurrentResponsesAndShowsTheViewerTheirOwnResponse() throws Exception {
        long survey = openResponseSurvey(bearer(approvedFan()));
        String japan = bearer(saveMember(MemberType.FAN));
        Member american = saveMember(MemberType.FAN);
        american.updateCountryCode("US");
        String usa = bearer(members.saveAndFlush(american));
        mvc.perform(put(SURVEYS + "/{id}/responses/me", survey).contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":2}")).andExpect(status().isUnauthorized());
        mvc.perform(respond(bearer(saveMember(MemberType.ARTIST)), survey, 2)).andExpect(status().isForbidden());
        mvc.perform(respond(japan, survey, 0)).andExpect(status().isBadRequest());
        mvc.perform(respond(japan, survey, 6)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SURVEY400_01"));
        mvc.perform(respond(japan, survey, 2)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countryCode").value("JP"))
                .andExpect(jsonPath("$.data.estimatedUnitPrice").value(12000));
        mvc.perform(respond(usa, survey, 3)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requestedQuantity").value(5))
                .andExpect(jsonPath("$.data.estimatedUnitPrice").value(10500));
        mvc.perform(respond(japan, survey, 4)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.respondentCount").value(2))
                .andExpect(jsonPath("$.data.requestedQuantity").value(7));
        mvc.perform(get(SURVEYS + "/{id}", survey)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.myResponse").isEmpty())
                .andExpect(jsonPath("$.data.countryResponses[0].isMyCountry").value(false));
        mvc.perform(get(SURVEYS + "/{id}", survey).header("Authorization", usa)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.myResponse.quantity").value(3))
                .andExpect(jsonPath("$.data.countryResponses[0].quantity").value(4))
                .andExpect(jsonPath("$.data.countryResponses[1].isMyCountry").value(true));

        var remove = delete(SURVEYS + "/{id}/responses/me", survey).header("Authorization", japan);
        mvc.perform(remove).andExpect(status().isOk()).andExpect(jsonPath("$.data.requestedQuantity").value(3));
        mvc.perform(remove).andExpect(status().isOk()).andExpect(jsonPath("$.data.respondentCount").value(1));
        jdbc.update("UPDATE surveys SET deadline = ? WHERE id = ?", LocalDateTime.now().minusSeconds(1), survey);
        mvc.perform(respond(japan, survey, 2)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SURVEY409_01"));
        mvc.perform(remove).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SURVEY409_01"));
    }

    @Test
    void serializesParallelResponseWritesAndKeepsASingleResponsePerFan() throws Exception {
        long survey = openResponseSurvey(bearer(approvedFan()));
        String first = bearer(saveMember(MemberType.FAN));
        String second = bearer(saveMember(MemberType.FAN));
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(3)) {
            var calls = List.of(first, first, second).stream().map(token -> pool.submit(() -> {
                start.await();
                return mvc.perform(respond(token, survey, 3)).andExpect(status().isOk()).andReturn();
            })).toList();
            start.countDown();
            for (var call : calls) call.get(15, TimeUnit.SECONDS);
        }
        mvc.perform(get(SURVEYS + "/{id}", survey)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.respondentCount").value(2))
                .andExpect(jsonPath("$.data.requestedQuantity").value(6));
    }

    @Test
    void listsOnlyTheFansOwnResponsesAndKeepsTheProfileCountInSync() throws Exception {
        long survey = openResponseSurvey(bearer(approvedFan()));
        String first = bearer(saveMember(MemberType.FAN));
        String second = bearer(saveMember(MemberType.FAN));
        String history = "/api/v1/members/me/survey-responses";
        mvc.perform(get(history)).andExpect(status().isUnauthorized());
        mvc.perform(respond(first, survey, 3)).andExpect(status().isOk());
        mvc.perform(respond(second, survey, 2)).andExpect(status().isOk());
        mvc.perform(get(history).param("page", "1").param("size", "1").header("Authorization", first))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));
        mvc.perform(get(history).header("Authorization", first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].surveyId").value(survey))
                .andExpect(jsonPath("$.data.content[0].quantity").value(3))
                .andExpect(jsonPath("$.data.content[0].closed").value(false));
        mvc.perform(get("/api/v1/members/me").header("Authorization", first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.surveyResponseCount").value(1));
        mvc.perform(delete(SURVEYS + "/{id}/responses/me", survey).header("Authorization", first)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/members/me").header("Authorization", first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.surveyResponseCount").value(0));
        jdbc.update("UPDATE surveys SET deadline = ? WHERE id = ?", LocalDateTime.now().minusSeconds(1), survey);
        mvc.perform(get(history).header("Authorization", second)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].quantity").value(2))
                .andExpect(jsonPath("$.data.content[0].status").value("OPEN"))
                .andExpect(jsonPath("$.data.content[0].closed").value(true));
    }

    private long openResponseSurvey(String owner) throws Exception {
        var body = Map.of("title", "수요조사 응답 테스트", "goodsType", "KEYRING", "imageFileIds", List.of(upload(owner)),
                "priceTiers", List.of(Map.of("minQuantity", 1, "unitPrice", 12000), Map.of("minQuantity", 5, "unitPrice", 10500)),
                "deadline", LocalDate.now().plusDays(1).toString(), "goalAmount", 330000, "maxQuantityPerPerson", 5);
        var result = mvc.perform(post(SURVEYS).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andExpect(status().isCreated()).andReturn();
        responseSurvey = json.readTree(result.getResponse().getContentAsString()).at("/data/surveyId").asLong();
        return responseSurvey;
    }

    private static MockHttpServletRequestBuilder respond(String token, long survey, int quantity) {
        return put(SURVEYS + "/{id}/responses/me", survey).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":" + quantity + "}");
    }

    @Test
    void registersForAnApprovedFanSnapshotsShippingAndReplaysWithoutDuplicateNotices() throws Exception {
        String admin = admin();
        Member artist = approvedFan();
        String token = bearer(artist);
        String follower = bearer(saveMember(MemberType.FAN));
        long artistId = jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, artist.getId());
        mvc.perform(put("/api/v1/artists/{id}/follow", artistId).header("Authorization", follower))
                .andExpect(status().isOk());
        long policy = setShipping(admin, 3200);
        long image = upload(token);
        var body = projectBody(image);
        long id = projectId(mvc.perform(request(token, body)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.goalQuantity").value(31))
                .andExpect(jsonPath("$.data.goalAmount").value(360001))
                .andExpect(jsonPath("$.data.operationPolicyVersion").value(policy))
                .andReturn().getResponse().getContentAsString());
        setShipping(admin, 4100);
        mvc.perform(request(token, body)).andExpect(status().isCreated()).andExpect(jsonPath("$.data.projectId").value(id));
        body.put("title", "다른 제목");
        mvc.perform(request(token, body)).andExpect(status().isConflict());
        mvc.perform(get(PROJECTS + "/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shipping.countries[0].feePerUnit").value(3200));
        mvc.perform(get(PROJECTS + "/{id}/quote", id).param("quantity", "1")
                        .header("Authorization", follower))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalAmount").value(15200));
        mvc.perform(get("/api/v1/notifications").header("Authorization", follower)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].type").value("NEW_PROJECT"));
    }

    @Test
    void rejectsUnapprovedUsersForeignFilesAndMissingPolicy() throws Exception {
        String token = bearer(approvedFan());
        String another = bearer(approvedFan());
        long image = upload(token);
        var body = projectBody(image);
        mvc.perform(request(bearer(saveMember(MemberType.FAN)), body)).andExpect(status().isForbidden());
        String admin = admin();
        setShipping(admin, 3000);
        mvc.perform(request(another, body)).andExpect(status().isNotFound());
        body.put("shipCountryCodes", List.of("KR"));
        mvc.perform(request(token, body)).andExpect(status().isBadRequest());
        mvc.perform(get(SETTINGS).header("Authorization", token)).andExpect(status().isForbidden());
        body.put("shipCountryCodes", List.of("JP"));
        body.put("sourceSurveyId", 123);
        mvc.perform(request(token, body)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROJECT409_51"));
    }

    @Test
    void hidesExpiredSurveysFromBothFeedsAndOpensAnOwnedSurveyAsAProject() throws Exception {
        String admin = admin();
        String owner = bearer(approvedFan());
        String other = bearer(approvedFan());
        long image = upload(owner);
        var surveyBody = Map.of("title", "달토끼 수요조사", "goodsType", "KEYRING", "imageFileIds", List.of(image),
                "priceTiers", List.of(Map.of("minQuantity", 30, "unitPrice", 11000)),
                "deadline", LocalDate.now().plusDays(1).toString(), "goalAmount", 330000);
        String surveyPath = "/api/v1/surveys";
        var create = post(surveyPath).header("Authorization", owner).header("Idempotency-Key", "moon-survey")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(surveyBody));
        mvc.perform(post(surveyPath).header("Authorization", other).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(surveyBody))).andExpect(status().isNotFound());
        var response = mvc.perform(create).andExpect(status().isCreated()).andReturn();
        long survey = json.readTree(response.getResponse().getContentAsString()).at("/data/surveyId").asLong();
        mvc.perform(create).andExpect(status().isCreated()).andExpect(jsonPath("$.data.surveyId").value(survey));
        mvc.perform(get(PROJECTS).param("status", "SURVEY").param("size", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].surveyId").value(survey))
                .andExpect(jsonPath("$.data.content[0].status").value("SURVEY"))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));
        mvc.perform(get("/api/v1/artists/me/studio-items").param("displayState", "ALL").header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(survey))
                .andExpect(jsonPath("$.data.content[0].type").value("SURVEY"));

        setShipping(admin, 2300);
        var project = projectBody(image);
        project.put("sourceSurveyId", survey);
        mvc.perform(request(owner, project)).andExpect(status().isConflict());
        jdbc.update("UPDATE surveys SET deadline = ? WHERE id = ?", LocalDateTime.now().minusDays(1), survey);
        mvc.perform(get(PROJECTS).param("status", "SURVEY")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty());
        mvc.perform(get("/api/v1/artists/me/studio-items").param("displayState", "SURVEY").header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        mvc.perform(get(surveyPath + "/{id}", survey)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closed").value(true)).andExpect(jsonPath("$.data.status").value("OPEN"));

        var paymentDeadline = LocalDate.now().plusDays(34).atTime(20, 30);
        project.put("paymentDeadline", paymentDeadline.toString());
        long projectId = projectId(mvc.perform(request(owner, project)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.paymentDeadline").value(paymentDeadline + ":00"))
                .andReturn().getResponse().getContentAsString());
        mvc.perform(get(surveyPath + "/{id}", survey)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OPENED_AS_PROJECT"))
                .andExpect(jsonPath("$.data.result.projectId").value(projectId));
    }

    @Test
    void exposesOwnedProjectAndFilteredParticipantsToTheArtistAndOperationalSummaryToTheAdmin() throws Exception {
        String admin = admin();
        String owner = bearer(approvedFan());
        String other = bearer(approvedFan());
        setShipping(admin, 2300);
        long id = projectId(mvc.perform(request(owner, projectBody(upload(owner)))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        Member fan = saveMember(MemberType.FAN);
        jdbc.update("""
                INSERT INTO participations (project_id, member_id, participation_type, status, country_code, quantity,
                                            payment_method_type, boarded_at, created_at, updated_at)
                VALUES (?, ?, 'BOARDING', 'BOARDING', 'JP', 1, 'CARD', ?, ?, ?)
                """, id, fan.getId(), CREATED_AT, CREATED_AT, CREATED_AT);
        jdbc.update("UPDATE projects SET status = 'PAYMENT', payment_deadline = ? WHERE id = ?",
                LocalDateTime.now().plusDays(1), id);
        String artistApi = "/api/v1/artists/me";
        mvc.perform(get(artistApi + "/studio-items").param("displayState", "PAYMENT").param("keyword", "토끼")
                        .header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(id));
        mvc.perform(get(artistApi + "/studio-items").header("Authorization", other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        mvc.perform(get(artistApi + "/projects/{id}", id).header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(get(artistApi + "/projects/{id}/participations", id).header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].nickname").value(fan.getNickname()))
                .andExpect(jsonPath("$.data.content[0].email").doesNotHaveJsonPath());
        mvc.perform(get(artistApi + "/projects/{id}/participations", id).param("paymentFilter", "PAID")
                        .header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        mvc.perform(get("/api/v1/admin/studio-items").param("onlyAttention", "true").param("keyword", "토끼")
                        .header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(id))
                .andExpect(jsonPath("$.data.content[0].attentionReasons[0]").value("PAYMENT_INCOMPLETE_RISK"))
                .andExpect(jsonPath("$.data.counts.ATTENTION").value(1));
        mvc.perform(get("/api/v1/admin/projects/{id}", id).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(0))
                .andExpect(jsonPath("$.data.countries[0].countryCode").value("JP"));
        mvc.perform(get("/api/v1/admin/projects/{id}", id).header("Authorization", owner))
                .andExpect(status().isForbidden());
        jdbc.update("UPDATE projects SET payment_completed_at = CURRENT_TIMESTAMP WHERE id = ?", id);
        mvc.perform(get(artistApi + "/studio-items").param("displayState", "PAYMENT_COMPLETE").header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(id));
    }

    @Test
    void validatesKStoryLengthBeforeSavingAndAcceptsTheUnicodeBoundary() throws Exception {
        String artist = bearer(approvedFan());
        setShipping(admin(), 2300);
        var body = projectBody(upload(artist));
        body.put("kStory", "가".repeat(22_000));
        mvc.perform(request(artist, body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"));

        String story = "가".repeat(16_000);
        body.put("kStory", story);
        long projectId = projectId(mvc.perform(request(artist, body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        assertThat(jdbc.queryForObject("SELECT k_story FROM projects WHERE id = ?", String.class, projectId))
                .isEqualTo(story);
    }

    @Test
    void filtersLegacyPaymentRiskWithThePriceTierGoalBeforePaging() throws Exception {
        String admin = admin();
        long below = saveProject("PRODUCTION", 0);
        long met = saveProject("PRODUCTION", 0);
        String tiers = "[{\"fromQuantity\":1,\"unitPrice\":12000},{\"fromQuantity\":2,\"unitPrice\":10500}]";
        jdbc.update("""
                UPDATE projects SET title = '기존 금액 목표 검증', status = 'PAYMENT', goal_amount = NULL,
                                    goal_quantity = 2, price_tiers = %s, payment_deadline = ?
                WHERE id IN (?, ?)
                """.formatted(jsonParameter()), tiers, LocalDateTime.now().plusDays(1), below, met);
        paidTicket(met, saveMember(MemberType.FAN), "JP", 1, "DEPARTURE_PENDING");
        paidTicket(met, saveMember(MemberType.FAN), "JP", 2, "DEPARTURE_PENDING");

        mvc.perform(get("/api/v1/admin/studio-items").param("keyword", "기존 금액 목표 검증")
                        .param("displayState", "PAYMENT").param("onlyAttention", "true").param("size", "1")
                        .header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(below))
                .andExpect(jsonPath("$.data.content[0].goalAmount").value(21000))
                .andExpect(jsonPath("$.data.content[0].attentionReasons[0]").value("PAYMENT_INCOMPLETE_RISK"))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1))
                .andExpect(jsonPath("$.data.counts.PAYMENT").value(2))
                .andExpect(jsonPath("$.data.counts.ATTENTION").value(1));
        mvc.perform(get("/api/v1/admin/projects/{id}", below).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.attentionReasons[0]").value("PAYMENT_INCOMPLETE_RISK"));
        mvc.perform(get("/api/v1/admin/projects/{id}", met).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.attentionReasons").isEmpty());
    }

    private long setShipping(String admin, int fee) throws Exception {
        var response = mvc.perform(get(SETTINGS).header("Authorization", admin))
                .andExpect(status().isOk()).andReturn();
        long version = json.readTree(response.getResponse().getContentAsString()).at("/data/version").asLong();
        var update = Map.of("expectedVersion", version, "countries", List.of(Map.of("countryCode", "JP",
                "tiers", List.of(Map.of("fromQuantity", 1, "feePerUnit", fee)))));
        mvc.perform(patch(SETTINGS + "/shipping").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(update)).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(version + 1));
        mvc.perform(patch(SETTINGS + "/shipping").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(update)).header("Authorization", admin))
                .andExpect(status().isConflict());
        return version + 1;
    }

    private Member approvedFan() {
        Member member = saveMember(MemberType.FAN);
        ReflectionTestUtils.setField(member, "artistStatus", ArtistStatus.APPROVED);
        member = members.saveAndFlush(member);
        jdbc.update("""
                INSERT INTO artists (member_id, artist_name, follower_count, is_verified, created_at, updated_at)
                VALUES (?, ?, 0, true, ?, ?)
                """, member.getId(), member.getNickname(), CREATED_AT, CREATED_AT);
        return member;
    }

    private String admin() {
        Member member = saveMember(MemberType.FAN);
        ReflectionTestUtils.setField(member, "role", MemberRole.ADMIN);
        return bearer(members.saveAndFlush(member));
    }

    private long upload(String token) throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", bytes);
        var file = new MockMultipartFile("file", "test.png", "image/png", bytes.toByteArray());
        var response = mvc.perform(multipart("/api/v1/files").file(file).param("purpose", "PROJECT_IMAGE")
                        .header("Authorization", token))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(response.getResponse().getContentAsString()).at("/data/fileId").asLong();
    }

    private MockHttpServletRequestBuilder request(String token, Map<String, Object> body) throws Exception {
        return post(PROJECTS).header("Authorization", token).header("Idempotency-Key", "register-test")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    private static Map<String, Object> projectBody(long image) {
        return new HashMap<>(Map.of("title", "토끼 키링", "goodsType", "KEYRING", "imageFileIds", List.of(image),
                "unitPrice", 12000, "goalAmount", 360001, "fundingEndDate", LocalDate.now().plusDays(30).toString(),
                "shipCountryCodes", List.of("JP"), "goodsInfo", Map.of("size", "5cm", "material", "종이", "composition", "키링"),
                "kStory", "달토끼 이야기", "introTexts", Map.of("ko", "소개")));
    }

    private long projectId(String response) throws Exception {
        return json.readTree(response).at("/data/projectId").asLong();
    }
}
