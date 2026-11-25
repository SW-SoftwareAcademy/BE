package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.*;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.report.entity.ReportTargetType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReportVisibilityIntegrationTest extends ReportTestSupport {
    @Autowired ArtistPostRepository posts;

    @Test
    void suspendedAccountsCannotReadOrProcessReportsWithPreviouslyIssuedTokens() throws Exception {
        String admin = admin();
        long adminId = jdbc.queryForObject("select id from members where active_session_id is not null and role='ADMIN' order by id desc limit 1", Long.class);
        jdbc.update("update members set status='SUSPENDED' where id=?", adminId);
        mvc.perform(get(ADMIN).header("Authorization", admin)).andExpect(status().isUnauthorized());
        var fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        jdbc.update("update members set status='SUSPENDED' where id=?", fan.getId());
        mvc.perform(post("/api/v1/reports").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(submission(saveProject("RECRUITING", 0)))).andExpect(status().isUnauthorized());
    }

    @Test
    void hidingPostRemovesPublicListDetailLikeAndDiscoveryPreviewButPreservesAdminOriginal() throws Exception {
        long project = saveProject("RECRUITING", 0), artist = artistId(project);
        var post = posts.save(new ArtistPost(artist, "보존할 게시물 원문", project, List.of("https://example.test/report.png")));
        long report = seed(ReportTargetType.POST, post.getId(), artist, "게시물 신고");
        String admin = admin(), fan = bearer(saveMember(MemberType.FAN));
        mvc.perform(get("/api/v1/posts/" + post.getId())).andExpect(status().isOk());
        resolve(admin, "POST", post.getId(), List.of(report), "HIDE_CONTENT", null, 1, null, 200);
        mvc.perform(get("/api/v1/posts/" + post.getId())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/artists/" + artist + "/posts")).andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        mvc.perform(put("/api/v1/posts/" + post.getId() + "/like").header("Authorization", fan)).andExpect(status().isNotFound());
        mvc.perform(get(ADMIN + "/POST/" + post.getId()).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.target.content").value("보존할 게시물 원문"))
                .andExpect(jsonPath("$.data.target.visibility").value("HIDDEN"));
        assertThat(sqlString("select content from posts where id=?", post.getId())).isEqualTo("보존할 게시물 원문");
        mvc.perform(get("/api/v1/artists/" + artist)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("https://example.test/report.png"))));
        mvc.perform(get("/api/v1/artists").param("keyword", "보존할 게시물 원문")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void hidingReviewRemovesSummaryAndHelpfulAccessWhilePreservingContentAndPayment() throws Exception {
        long project = saveProject("SHIPPED", 0), artist = artistId(project);
        long ticket = paidTicket(project, saveMember(MemberType.FAN), "JP", 1, "RECEIVED");
        jdbc.update("insert into reviews(participation_id,goods_rating,schedule_rating,communication_rating,content,helpful_count,created_at) values(?,'좋아요','지켰어요','친절했어요',?,0,?)",
                ticket, "숨겨도 보존되는 후기", CREATED_AT);
        long review = jdbc.queryForObject("select id from reviews where participation_id=?", Long.class, ticket);
        long report = seed(ReportTargetType.REVIEW, review, artist, "후기 신고");
        String admin = admin();
        mvc.perform(get("/api/v1/artists/" + artist + "/reviews")).andExpect(status().isOk()).andExpect(jsonPath("$.data.summary.totalCount").value(1));
        resolve(admin, "REVIEW", review, List.of(report), "HIDE_CONTENT", null, 1, null, 200);
        mvc.perform(get("/api/v1/artists/" + artist + "/reviews")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty()).andExpect(jsonPath("$.data.summary.totalCount").value(0));
        mvc.perform(put("/api/v1/reviews/" + review + "/helpful").header("Authorization", bearer(saveMember(MemberType.FAN)))).andExpect(status().isNotFound());
        mvc.perform(get(ADMIN + "/REVIEW/" + review).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.target.content").value("숨겨도 보존되는 후기"))
                .andExpect(jsonPath("$.data.target.visibility").value("HIDDEN"));
        assertThat(sqlString("select status from payments where participation_id=?", ticket)).isEqualTo("PAID");
    }

    @Test
    void revokedArtistCannotUseStudioOrReapplyThroughExistingApprovalFlow() throws Exception {
        long project = saveProject("PRODUCTION", 0), artist = artistId(project);
        String owner = owner(project), admin = admin();
        long report = seed(ReportTargetType.ARTIST, artist, artist, "직접 인증 해제");
        resolve(admin, "ARTIST", artist, List.of(report), "REVOKE_VERIFICATION", null, 1, null, 200);
        mvc.perform(get("/api/v1/artists/me/studio-items").header("Authorization", owner)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/artists/me/projects/" + project).header("Authorization", owner)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/artist-applications").header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("artistName", "복구 우회 시도", "agreements", List.of(
                        Map.of("termsId", "a", "agreed", true), Map.of("termsId", "b", "agreed", true),
                        Map.of("termsId", "c", "agreed", true), Map.of("termsId", "d", "agreed", true)))))).andExpect(status().isForbidden());
        assertThat(sqlString("select m.artist_status from members m join artists a on a.member_id=m.id where a.id=?", artist)).isEqualTo("REVOKED");
    }

    @Test
    void takenDownProjectRejectsNewBoardingAndCardCheckoutAndKeepsTicketReadable() throws Exception {
        long project = saveProject("PAYMENT", 0);
        var fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long ticket = ticketWithPayment(project, fan, "JP", 1, "PAYMENT_PENDING", "ACTION_REQUIRED");
        jdbc.update("update payments set pg_payment_id=?,charge_currency='USD',charge_amount_minor=920,payment_deadline=? where participation_id=?",
                "jogakbocard" + UUID.randomUUID().toString().replace("-", ""), java.time.LocalDateTime.now().plusDays(2), ticket);
        mvc.perform(get("/api/v1/participations/" + ticket + "/payment").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pgPayment").isNotEmpty())
                .andExpect(jsonPath("$.data.canPay").value(true));
        long report = submit(project, bearer(saveMember(MemberType.FAN)));
        resolve(admin(), "PROJECT", project, List.of(report), "TAKE_DOWN_PROJECT", "정책 확인", revision(project), null, 200);
        mvc.perform(post(PROJECTS + "/" + project + "/participations").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1,\"paymentMethodType\":\"CARD\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/participations/" + ticket + "/payment").header("Authorization", token)).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/participations/" + ticket).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.project.status").value("TAKEN_DOWN"))
                .andExpect(jsonPath("$.data.status").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.data.paymentProgress").isEmpty());
        mvc.perform(get("/api/v1/participations/" + ticket + "/payment").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.project.status").value("TAKEN_DOWN"))
                .andExpect(jsonPath("$.data.canPay").value(false))
                .andExpect(jsonPath("$.data.checkoutState").value("EXPIRED"))
                .andExpect(jsonPath("$.data.pgPayment").isEmpty()).andExpect(jsonPath("$.data.charge").isNotEmpty());
        mvc.perform(get(PROJECTS + "/" + project)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refundStatus").value("POLICY_PENDING")).andExpect(jsonPath("$.data.artist").isEmpty());
        assertThat(sqlString("select status from payments where participation_id=?", ticket)).isEqualTo("ACTION_REQUIRED");
    }

    @Test
    void legacyTakenDownProjectDoesNotInventRefundWorkOrCompletion() throws Exception {
        long project = saveProject("TAKEN_DOWN", 0);
        mvc.perform(get(PROJECTS + "/" + project)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TAKEN_DOWN"))
                .andExpect(jsonPath("$.data.refundStatus").isEmpty());
    }

    @Test
    void competingAdministratorsDoNotWarnTwiceFromSameVersion() throws Exception {
        long project = saveProject("RECRUITING", 0);
        long report = submit(project, bearer(saveMember(MemberType.FAN))), version = revision(project);
        String oneAdmin = admin(), twoAdmin = admin();
        var payload = json.writeValueAsString(Map.of("reportIds", List.of(report), "action", "WARN_ARTIST", "reason", "경합 검토", "expectedVersion", version));
        try (var executor = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            List<Future<Integer>> futures = new ArrayList<>();
            for (String token : List.of(oneAdmin, twoAdmin)) futures.add(executor.submit(() -> {
                gate.await(); return mvc.perform(post(ADMIN + "/PROJECT/" + project + "/resolution").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(payload)).andReturn().getResponse().getStatus();
            }));
            gate.countDown();
            assertThat(List.of(futures.get(0).get(15, TimeUnit.SECONDS), futures.get(1).get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 409);
        }
        assertThat(jdbc.queryForObject("select warning_count from artists where id=?", Integer.class, artistId(project))).isEqualTo(1);
    }
}
