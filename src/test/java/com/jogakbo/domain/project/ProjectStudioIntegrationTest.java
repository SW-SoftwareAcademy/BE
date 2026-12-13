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
        String artistViewer = bearer(saveMember(MemberType.ARTIST));
        mvc.perform(respond(artistViewer, survey, 2)).andExpect(status().isOk());
        mvc.perform(delete(SURVEYS + "/{id}/responses/me", survey).header("Authorization", artistViewer)).andExpect(status().isOk());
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

    @Test
    void managesOwnedSurveyResultsAndNotifiesActiveRespondentsOnce() throws Exception {
        String owner = bearer(approvedFan());
        String other = bearer(approvedFan());
        String admin = admin();
        setShipping(admin, 2300);
        long survey = openResponseSurvey(owner);
        Member fan = saveMember(MemberType.FAN);
        String respondent = bearer(fan);
        String withdrawn = bearer(saveMember(MemberType.FAN));
        String removed = bearer(saveMember(MemberType.FAN));
        mvc.perform(respond(respondent, survey, 3)).andExpect(status().isOk());
        mvc.perform(respond(withdrawn, survey, 2)).andExpect(status().isOk());
        mvc.perform(respond(removed, survey, 1)).andExpect(status().isOk());
        mvc.perform(delete(SURVEYS + "/{id}/responses/me", survey).header("Authorization", removed)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/members/me/withdrawal").header("Authorization", withdrawn).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"OTHER\",\"confirmed\":true}")).andExpect(status().isOk());

        String studio = "/api/v1/artists/me/surveys/{id}";
        mvc.perform(get(studio, survey).header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(get(studio, survey).header("Authorization", respondent)).andExpect(status().isForbidden());
        mvc.perform(get(studio, survey).header("Authorization", owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(0)).andExpect(jsonPath("$.data.allowedActions[0]").value("CLOSE_EARLY"));
        mvc.perform(get(studio + "/responses", survey).header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(get(studio + "/responses", survey).header("Authorization", owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[1].nickname").value(fan.getNickname()))
                .andExpect(jsonPath("$.data.content[1].email").doesNotHaveJsonPath());
        mvc.perform(get("/api/v1/admin/studio-items").param("displayState", "SURVEY").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(survey))
                .andExpect(jsonPath("$.data.content[0].respondentCount").value(2))
                .andExpect(jsonPath("$.data.content[0].requestedQuantity").value(5))
                .andExpect(jsonPath("$.data.content[0].participantCount").value(0));

        mvc.perform(cancelSurvey(owner, survey, 0, "다음 기획에서 만나요.")).andExpect(status().isConflict());
        jdbc.update("UPDATE surveys SET deadline = ? WHERE id = ?", LocalDateTime.now().minusSeconds(1), survey);
        mvc.perform(get(studio, survey).header("Authorization", owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countryResponses[0].shippingSupported").value(true))
                .andExpect(jsonPath("$.data.suggestedProjectAmount").value(52500))
                .andExpect(jsonPath("$.data.allowedActions[0]").value("OPEN_PROJECT"))
                .andExpect(jsonPath("$.data.allowedActions[1]").value("CANCEL"));
        mvc.perform(cancelSurvey(other, survey, 0, "다음 기획에서 만나요.")).andExpect(status().isNotFound());
        mvc.perform(cancelSurvey(owner, survey, 1, "다음 기획에서 만나요.")).andExpect(status().isConflict());
        var cancellation = cancelSurvey(owner, survey, 0, "다음 기획에서 만나요.");
        mvc.perform(cancellation).andExpect(status().isOk()).andExpect(jsonPath("$.data.notifiedCount").value(1));
        mvc.perform(cancellation).andExpect(status().isOk()).andExpect(jsonPath("$.data.notifiedCount").value(1));
        mvc.perform(cancelSurvey(owner, survey, 0, "다른 문구")).andExpect(status().isConflict());
        mvc.perform(get(studio, survey).header("Authorization", owner)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1)).andExpect(jsonPath("$.data.allowedActions").isEmpty());
        mvc.perform(get(SURVEYS + "/{id}", survey)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.respondentCount").value(2))
                .andExpect(jsonPath("$.data.result.artistMessage").value("다음 기획에서 만나요."));
        mvc.perform(get("/api/v1/notifications").header("Authorization", respondent)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].type").value("SURVEY_RESULT"))
                .andExpect(jsonPath("$.data.content[0].target.id").value(survey));
        mvc.perform(get("/api/v1/notifications").header("Authorization", removed)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty());
        mvc.perform(get("/api/v1/artists/me/studio-items").param("displayState", "SURVEY_CLOSED").header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(survey))
                .andExpect(jsonPath("$.data.content[0].requestedQuantity").value(5));

        var project = projectBody(upload(owner));
        project.put("sourceSurveyId", survey);
        mvc.perform(request(owner, project)).andExpect(status().isConflict());
    }

    @Test
    void documentsSurveyOptionsAndExamplesInSwagger() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/surveys/{surveyId}'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/surveys/{surveyId}/responses/me'].put.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/surveys/{surveyId}/cancellation'].post.description").isNotEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/artists/me/surveys/{surveyId}/responses'].get.responses['404']").exists())
                .andExpect(jsonPath("$.components.schemas.SurveyResponseRequest.properties.quantity.example").value(2))
                .andExpect(jsonPath("$.components.schemas.SurveyDetail.properties.surveyType.enum[0]").value("NORMAL"))
                .andExpect(jsonPath("$.components.schemas.SurveyResponseHistory.properties.closed.example").value(false))
                .andExpect(jsonPath("$.components.schemas.SurveyCancellationRequest.properties.expectedVersion.example").value(0))
                .andExpect(jsonPath("$.components.schemas.SurveyStudioDetail.properties.allowedActions.items.enum[0]").value("OPEN_PROJECT"));
    }

    private MockHttpServletRequestBuilder cancelSurvey(String token, long surveyId, long version, String message) throws Exception {
        return post(SURVEYS + "/{id}/cancellation", surveyId).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                        Map.of("expectedVersion", version, "artistMessage", message)));
    }

    @Test
    void rejectsZeroSurveyUnitPriceBeforeSaving() throws Exception {
        String owner=bearer(approvedFan());
        long before=jdbc.queryForObject("select count(*) from surveys",Long.class);
        var body=Map.of("title","단가 검증","goodsType","KEYRING","imageFileIds",List.of(upload(owner)),
                "priceTiers",List.of(Map.of("minQuantity",100,"unitPrice",0)),
                "deadline",LocalDate.now().plusDays(1).toString(),"goalAmount",330000);
        mvc.perform(post(SURVEYS).header("Authorization",owner).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("select count(*) from surveys",Long.class)).isEqualTo(before);
    }

    @Test
    void profileSurveyCardAndBothDetailsReturnTheSameCalendarDeadline() throws Exception {
        Member artist=approvedFan();
        String owner=bearer(artist);
        long survey=openResponseSurvey(owner);
        long artistId=jdbc.queryForObject("select id from artists where member_id=?",Long.class,artist.getId());
        var result=mvc.perform(get(SURVEYS+"/{id}",survey)).andExpect(status().isOk()).andReturn();
        String deadline=json.readTree(result.getResponse().getContentAsString()).at("/data/deadline").asText();
        mvc.perform(get("/api/v1/artists/{id}/boats",artistId).param("status","SURVEY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.surveyId == "+survey+")].deadline").value(org.hamcrest.Matchers.contains(deadline)));
        mvc.perform(get("/api/v1/artists/me/surveys/{id}",survey).header("Authorization",owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.deadline").value(deadline));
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
        String respondent = bearer(saveMember(MemberType.FAN));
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
        mvc.perform(respond(respondent, survey, 2)).andExpect(status().isOk());
        Long artistId = jdbc.queryForObject("SELECT artist_id FROM surveys WHERE id = ?", Long.class, survey);
        mvc.perform(put("/api/v1/artists/{id}/follow", artistId).header("Authorization", respondent)).andExpect(status().isOk());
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
        mvc.perform(request(owner, project)).andExpect(status().isCreated()).andExpect(jsonPath("$.data.projectId").value(projectId));
        mvc.perform(cancelSurvey(owner, survey, 0, "다른 결과")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/notifications").header("Authorization", respondent)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].type").value("PROJECT_OPENED"))
                .andExpect(jsonPath("$.data.content[0].target.id").value(projectId));
        mvc.perform(get("/api/v1/members/me/survey-responses").header("Authorization", respondent)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].status").value("OPENED_AS_PROJECT"))
                .andExpect(jsonPath("$.data.content[0].projectId").value(projectId));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM participations WHERE project_id = ?", Long.class, projectId)).isZero();
    }

    @Test
    void acceptsTheProposalOnSurveyPublicationAndFollowsItsLineageToAProject() throws Exception {
        Member artist = approvedFan();
        String owner = bearer(artist);
        Member fanMember = saveMember(MemberType.FAN);
        String fan = bearer(fanMember);
        long artistId = jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, artist.getId());
        long proposalId = sendProposal(fan, artistId);
        mvc.perform(get("/api/v1/artists/me/proposals/{id}", proposalId).header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("SENT"));
        long image = upload(owner);
        var survey = new HashMap<String, Object>(Map.of("title", "제안에서 열린 조사", "goodsType", "KEYRING",
                "imageFileIds", List.of(Long.MAX_VALUE), "priceTiers", List.of(Map.of("minQuantity", 1, "unitPrice", 12000)),
                "deadline", LocalDate.now().plusDays(1).toString(), "goalAmount", 330000, "sourceProposalId", proposalId));
        mvc.perform(surveyRequest(bearer(approvedFan()), survey)).andExpect(status().isConflict());
        mvc.perform(surveyRequest(owner, survey)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/artists/me/proposals/{id}", proposalId).header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("SENT"));
        survey.put("imageFileIds", List.of(image));
        var created = mvc.perform(surveyRequest(owner, survey)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.sourceProposalId").value(proposalId))
                .andExpect(jsonPath("$.data.proposalStatus").value("OPENED_AS_SURVEY")).andReturn();
        long surveyId = json.readTree(created.getResponse().getContentAsString()).at("/data/surveyId").asLong();
        responseSurvey = surveyId;
        mvc.perform(surveyRequest(owner, survey)).andExpect(status().isCreated()).andExpect(jsonPath("$.data.surveyId").value(surveyId));
        mvc.perform(get(SURVEYS + "/{id}", surveyId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sourceProposal.proposerNickname").value(fanMember.getNickname()));
        mvc.perform(get("/api/v1/members/me/proposals").header("Authorization", fan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].status").value("OPENED_AS_SURVEY"))
                .andExpect(jsonPath("$.data.content[0].surveyId").value(surveyId));
        mvc.perform(respond(fan, surveyId, 2)).andExpect(status().isOk());
        mvc.perform(put("/api/v1/artists/{id}/follow", artistId).header("Authorization", fan)).andExpect(status().isOk());

        setShipping(admin(), 2300);
        jdbc.update("UPDATE surveys SET deadline = ? WHERE id = ?", LocalDateTime.now().minusSeconds(1), surveyId);
        var project = projectBody(image);
        project.put("sourceProposalId", proposalId);
        mvc.perform(request(owner, project)).andExpect(status().isConflict());
        project.put("sourceSurveyId", surveyId);
        project.put("sourceProposalId", Long.MAX_VALUE);
        mvc.perform(request(owner, project)).andExpect(status().isConflict());
        project.remove("sourceProposalId");
        long projectId = projectId(mvc.perform(request(owner, project)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        mvc.perform(request(owner, project)).andExpect(status().isCreated()).andExpect(jsonPath("$.data.projectId").value(projectId));
        mvc.perform(surveyRequest(owner, survey)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.proposalStatus").value("OPENED_AS_SURVEY"));
        mvc.perform(get("/api/v1/members/me/proposals").header("Authorization", fan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].status").value("OPENED_AS_PROJECT"))
                .andExpect(jsonPath("$.data.content[0].surveyId").value(surveyId))
                .andExpect(jsonPath("$.data.content[0].projectId").value(projectId));
        mvc.perform(get("/api/v1/notifications").header("Authorization", fan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.content[0].type").value("PROPOSAL_RESULT"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM participations WHERE project_id = ?", Long.class, projectId)).isZero();
    }

    @Test
    void directlyPublishesAnOwnedProposalAndCannotDeclineItAfterwards() throws Exception {
        Member artist = approvedFan();
        String owner = bearer(artist);
        String fan = bearer(saveMember(MemberType.FAN));
        long artistId = jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, artist.getId());
        long proposalId = sendProposal(fan, artistId);
        setShipping(admin(), 2300);
        var project = projectBody(upload(owner));
        project.put("sourceProposalId", proposalId);
        long projectId = projectId(mvc.perform(request(owner, project)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        mvc.perform(post("/api/v1/proposals/{id}/decline", proposalId).header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/artists/me/proposals").param("bucket", "ACCEPTED").header("Authorization", owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.counts.accepted").value(1))
                .andExpect(jsonPath("$.data.content[0].projectId").value(projectId));
        mvc.perform(get("/api/v1/notifications").header("Authorization", fan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].target.id").value(proposalId));
    }

    private long sendProposal(String fan, long artistId) throws Exception {
        var response = mvc.perform(post("/api/v1/artists/{id}/proposals", artistId).header("Authorization", fan)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                        "goodsType", "KEYRING", "message", "굿즈 제안")))).andExpect(status().isCreated()).andReturn();
        return json.readTree(response.getResponse().getContentAsString()).at("/data/proposalId").asLong();
    }

    @Test
    void storesExpectedSurveySpecWithoutChangingProjectShippingAndRejectsChangedRetries() throws Exception {
        String owner = bearer(approvedFan());
        var body = surveyBody(upload(owner));
        body.put("spec", Map.of("description", " 5×7cm 아크릴 ", "shipCountryCodes", List.of("US", "JP"),
                "shipNote", " 필리핀은 수요에 따라 검토 "));
        long id = json.readTree(mvc.perform(surveyRequest(owner, body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).at("/data/surveyId").asLong();
        responseSurvey = id;
        mvc.perform(get(SURVEYS + "/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.spec.description").value("5×7cm 아크릴"))
                .andExpect(jsonPath("$.data.spec.shipCountryCodes[0]").value("US"))
                .andExpect(jsonPath("$.data.spec.shipCountryCodes[1]").value("JP"))
                .andExpect(jsonPath("$.data.spec.shipNote").value("필리핀은 수요에 따라 검토"));
        mvc.perform(surveyRequest(owner, body)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.surveyId").value(id));
        body.put("spec", Map.of("description", "다른 사양"));
        mvc.perform(surveyRequest(owner, body)).andExpect(status().isConflict());
        jdbc.update("UPDATE surveys SET deadline = ? WHERE id = ?", LocalDateTime.now().minusDays(1), id);
        setShipping(admin(), 2300);
        var project = projectBody(upload(owner));
        project.put("sourceSurveyId", id);
        long projectId = projectId(mvc.perform(request(owner, project)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        assertThat(jdbc.queryForList("SELECT country_code FROM project_countries WHERE project_id = ?", String.class, projectId))
                .containsExactly("JP");
    }

    @Test
    void validatesOptionalSurveySpecBeforeAcceptingItsProposalAndKeepsLegacyNulls() throws Exception {
        Member artist = approvedFan();
        String owner = bearer(artist);
        long artistId = jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, artist.getId());
        long proposal = sendProposal(bearer(saveMember(MemberType.FAN)), artistId);
        var body = surveyBody(upload(owner));
        body.put("sourceProposalId", proposal);
        for (var invalid : List.of(Map.of("shipCountryCodes", List.of("JP", "JP")),
                Map.of("shipCountryCodes", List.of("jp")), Map.of("shipCountryCodes", List.of("JPN")), Map.of("shipCountryCodes", List.of("ZZ")),
                Map.of("description", "가".repeat(21846)), Map.of("shipNote", "가".repeat(21846)))) {
            body.put("spec", invalid);
            mvc.perform(surveyRequest(owner, body)).andExpect(status().isBadRequest());
        }
        assertThat(jdbc.queryForObject("SELECT status FROM goods_proposals WHERE id = ?", String.class, proposal)).isEqualTo("SENT");
        body.remove("spec");
        long id = json.readTree(mvc.perform(surveyRequest(owner, body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).at("/data/surveyId").asLong();
        responseSurvey = id;
        mvc.perform(get(SURVEYS + "/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.spec.description").doesNotExist())
                .andExpect(jsonPath("$.data.spec.shipCountryCodes").isEmpty())
                .andExpect(jsonPath("$.data.spec.shipNote").doesNotExist());
    }

    @Test
    void serializesProjectConversionAgainstCancellationAndRollsBackInvalidPublication() throws Exception {
        Member artist = approvedFan();
        String owner = bearer(artist);
        long artistId = jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, artist.getId());
        String fan = bearer(saveMember(MemberType.FAN));
        long proposal = sendProposal(fan, artistId);
        long image = upload(owner);
        var body = surveyBody(image);
        body.put("sourceProposalId", proposal);
        long id = json.readTree(mvc.perform(surveyRequest(owner, body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).at("/data/surveyId").asLong();
        responseSurvey = id;
        mvc.perform(respond(fan, id, 2)).andExpect(status().isOk());
        jdbc.update("UPDATE surveys SET deadline = ? WHERE id = ?", LocalDateTime.now().minusDays(1), id);
        setShipping(admin(), 2300);
        var project = projectBody(image);
        project.put("sourceSurveyId", id);
        project.put("imageFileIds", List.of(Long.MAX_VALUE));
        mvc.perform(request(owner, project)).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT status FROM surveys WHERE id = ?", String.class, id)).isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("SELECT status FROM goods_proposals WHERE id = ?", String.class, proposal)).isEqualTo("OPENED_AS_SURVEY");
        project.put("imageFileIds", List.of(image));
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var opening = pool.submit(() -> { start.await(); return mvc.perform(request(owner, project)).andReturn().getResponse().getStatus(); });
            var cancelling = pool.submit(() -> { start.await(); return mvc.perform(cancelSurvey(owner, id, 0, "다음에 만나요")).andReturn().getResponse().getStatus(); });
            start.countDown();
            int opened = opening.get(20, TimeUnit.SECONDS);
            int cancelled = cancelling.get(20, TimeUnit.SECONDS);
            assertThat((opened == 201 && cancelled == 409) || (opened == 409 && cancelled == 200)).isTrue();
            String state = jdbc.queryForObject("SELECT status FROM surveys WHERE id = ?", String.class, id);
            assertThat(state).isEqualTo(opened == 201 ? "OPENED_AS_PROJECT" : "CANCELLED");
            assertThat(jdbc.queryForObject("SELECT status FROM goods_proposals WHERE id = ?", String.class, proposal))
                    .isEqualTo(opened == 201 ? "OPENED_AS_PROJECT" : "OPENED_AS_SURVEY");
        }
    }

    private static Map<String, Object> surveyBody(long image) {
        return new HashMap<>(Map.of("title", "예상 사양 수요조사", "goodsType", "KEYRING", "imageFileIds", List.of(image),
                "priceTiers", List.of(Map.of("minQuantity", 1, "unitPrice", 12000)),
                "deadline", LocalDate.now().plusDays(1).toString(), "goalAmount", 330000));
    }

    private MockHttpServletRequestBuilder surveyRequest(String owner, Map<String, Object> body) throws Exception {
        return post(SURVEYS).header("Authorization", owner).header("Idempotency-Key", "proposal-to-survey")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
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
