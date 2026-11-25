package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.*;
import com.jogakbo.domain.report.entity.*;
import com.jogakbo.domain.report.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MvcResult;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReportIntegrationTest extends ReportTestSupport {

    @Test
    void newKeysOnCachedRequestsRemainBoundAndCannotBeReusedForDifferentActions() throws Exception {
        long project = saveProject("RECRUITING", 0);
        String admin = admin();
        long report = submit(project, bearer(saveMember(MemberType.FAN))), version = revision(project);
        var original = resolve(admin, "PROJECT", project, List.of(report), "WARN_ARTIST", "확정 경고", version, null, 200);
        for (String key : List.of("cached-one-" + project, "cached-two-" + project)) {
            assertThat(resolve(admin, "PROJECT", project, List.of(report), "WARN_ARTIST", "확정 경고", version, key, 200)).isEqualTo(original);
            long next = submit(project, bearer(saveMember(MemberType.FAN)));
            resolve(admin, "PROJECT", project, List.of(next), "NO_ISSUE", null, revision(project), key, 409);
            assertThat(sqlString("select status from reports where id=?", next)).isEqualTo("RECEIVED");
        }
        assertThat(jdbc.queryForObject("select warning_count from artists where id=?", Integer.class, artistId(project))).isEqualTo(1);
    }

    @Test
    void warningInvalidatesOtherTargetDetailsForTheSameArtist() throws Exception {
        long project = saveProject("RECRUITING", 0), other = copyProject(project, "PAYMENT");
        long first = submit(project, bearer(saveMember(MemberType.FAN)));
        long second = submit(other, bearer(saveMember(MemberType.FAN)));
        long oldVersion = revision(other);
        String admin = admin();
        resolve(admin, "PROJECT", project, List.of(first), "WARN_ARTIST", "첫 조치", revision(project), null, 200);
        resolve(admin, "PROJECT", other, List.of(second), "WARN_ARTIST", "오래된 화면", oldVersion, null, 409);
        assertThat(sqlString("select status from reports where id=?", second)).isEqualTo("RECEIVED");
    }

    @Test
    void resultNoticesUseEachReportersStoredLanguageWithoutLeakingOtherReports() throws Exception {
        long project = saveProject("RECRUITING", 0);
        var expected = Map.of("ko", "신고 처리 결과", "en", "Report result", "ja", "通報の処理結果", "fil", "Resulta ng ulat");
        Map<Long, String> recipients = new HashMap<>();
        List<Long> ids = new ArrayList<>();
        for (var entry : expected.entrySet()) {
            var fan = saveMember(MemberType.FAN);
            fan.updatePreferredLanguage(entry.getKey()); members.saveAndFlush(fan);
            ids.add(submit(project, bearer(fan)));
            recipients.put(fan.getId(), entry.getValue());
        }
        resolve(admin(), "PROJECT", project, ids, "NO_ISSUE", null, revision(project), null, 200);
        for (var entry : recipients.entrySet()) {
            assertThat(sqlString("select title from notifications where member_id=?", entry.getKey())).isEqualTo(entry.getValue());
        }
    }

    @Test
    void submitRequiresActiveFanAndDoesNotExposeReporter() throws Exception {
        long project = saveProject("RECRUITING", 0);
        var fan = saveMember(MemberType.FAN);
        String body = json.writeValueAsString(Map.of("targetType", "PROJECT", "targetId", project, "reason", "CHARACTER_THEFT", "detail", "신고자 비공개 근거"));
        mvc.perform(post("/api/v1/reports").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/reports").header("Authorization", owner(project)).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        var response = mvc.perform(post("/api/v1/reports").header("Authorization", bearer(fan)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("RECEIVED"))
                .andExpect(jsonPath("$.data.reporterNickname").doesNotExist()).andExpect(jsonPath("$.data.detail").doesNotExist()).andReturn();
        assertThat(data(response).get("reportId").asLong()).isPositive();
        mvc.perform(get(ADMIN + "/PROJECT/" + project).header("Authorization", owner(project))).andExpect(status().isForbidden());
        mvc.perform(get(PROJECTS + "/" + project)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("신고자 비공개 근거"))));
    }

    @Test
    void validatesReasonsDetailTypeAndMissingProject() throws Exception {
        String fan = bearer(saveMember(MemberType.FAN));
        long project = saveProject("RECRUITING", 0);
        for (String reason : List.of("CHARACTER_THEFT", "AI_GENERATED", "OFF_PLATFORM_PAYMENT", "FALSE_INFORMATION", "OTHER")) {
            long id = saveProject("RECRUITING", 0);
            mvc.perform(post("/api/v1/reports").header("Authorization", fan).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("targetType", "PROJECT", "targetId", id, "reason", reason)))).andExpect(status().isCreated());
        }
        for (Map<String, Object> request : List.<Map<String, Object>>of(
                Map.of("targetType", "POST", "targetId", project, "reason", "OTHER"),
                Map.of("targetType", "PROJECT", "targetId", project),
                Map.of("targetType", "PROJECT", "targetId", project, "reason", "OTHER", "detail", "a".repeat(501)),
                Map.of("targetType", "PROJECT", "targetId", 0, "reason", "OTHER"),
                Map.of("targetType", "PROJECT", "targetId", project, "reason", "INVALID"))) {
            mvc.perform(post("/api/v1/reports").header("Authorization", fan).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(request))).andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/v1/reports").header("Authorization", fan).contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetType\":\"PROJECT\",\"targetId\":999999999,\"reason\":\"OTHER\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PROJECT404_01"));
    }

    @Test
    void duplicatePendingReportIsRejectedButNewReportAfterResolutionIsAllowed() throws Exception {
        long project = saveProject("RECRUITING", 0);
        String fan = bearer(saveMember(MemberType.FAN)), admin = admin();
        long report = submit(project, fan);
        mvc.perform(post("/api/v1/reports").header("Authorization", fan).contentType(MediaType.APPLICATION_JSON).content(submission(project)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REPORT409_01"));
        resolve(admin, "PROJECT", project, List.of(report), "NO_ISSUE", null, revision(project), null, 200);
        assertThat(submit(project, fan)).isNotEqualTo(report);
    }

    @Test
    void groupedSearchCountsAndDetailAreAdminOnlyAndReadOnly() throws Exception {
        long project = saveProject("RECRUITING", 0);
        String keyword = "신고검색" + project;
        jdbc.update("update projects set title = ? where id = ?", keyword, project);
        String admin = admin();
        submit(project, bearer(saveMember(MemberType.FAN)));
        submit(project, bearer(saveMember(MemberType.FAN)));
        long version = revision(project);
        mvc.perform(get(ADMIN)).andExpect(status().isUnauthorized());
        mvc.perform(get(ADMIN).header("Authorization", bearer(saveMember(MemberType.FAN)))).andExpect(status().isForbidden());
        mvc.perform(get(ADMIN).header("Authorization", admin).param("keyword", keyword).param("targetType", "PROJECT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].pendingReportCount").value(2))
                .andExpect(jsonPath("$.data.counts.pendingTargets").value(1)).andExpect(jsonPath("$.data.counts.PROJECT").value(1))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));
        mvc.perform(get(ADMIN + "/PROJECT/" + project).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.reports.length()").value(2))
                .andExpect(jsonPath("$.data.reports[0].reporterNickname").isString())
                .andExpect(jsonPath("$.data.allowedActions").value(org.hamcrest.Matchers.hasItem("TAKE_DOWN_PROJECT")));
        assertThat(revision(project)).isEqualTo(version);
        mvc.perform(get(ADMIN).header("Authorization", admin).param("keyword", UUID.randomUUID().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        for (String param : List.of("page", "size")) mvc.perform(get(ADMIN).header("Authorization", admin).param(param, "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void noIssueClosesOnlySelectedReportsAndNotifiesOnlyTheirReporters() throws Exception {
        long project = saveProject("PAYMENT", 0);
        var fan = saveMember(MemberType.FAN);
        long selected = submit(project, bearer(fan));
        long remaining = submit(project, bearer(saveMember(MemberType.FAN)));
        var result = resolve(admin(), "PROJECT", project, List.of(selected), "NO_ISSUE", null, revision(project), null, 200);
        assertThat(sqlString("select status from reports where id = ?", selected)).isEqualTo("PROCESSED");
        assertThat(sqlString("select status from reports where id = ?", remaining)).isEqualTo("RECEIVED");
        assertThat(sqlString("select status from projects where id = ?", project)).isEqualTo("PAYMENT");
        assertThat(jdbc.queryForObject("select count(*) from notifications where member_id = ? and notification_type = 'REPORT_RESULT'", Long.class, fan.getId())).isEqualTo(1);
        assertThat(sqlString("select body from notifications where member_id = ?", fan.getId())).contains("문제를 확인하지 못했습니다");
        long audit = result.get("auditLogId").asLong();
        assertThat(sqlString("select reason from operation_audit_logs where id = ?", audit)).isEqualTo("NO_ISSUE");
        assertThat(sqlString("select before_values from operation_audit_logs where id = ?", audit)).contains("warningCount");
    }

    @Test
    void rejectsStaleVersionForeignReportsDuplicateIdsAndMissingReasonsWithoutSideEffects() throws Exception {
        long project = saveProject("RECRUITING", 0), other = saveProject("RECRUITING", 0);
        String admin = admin();
        long report = submit(project, bearer(saveMember(MemberType.FAN))), foreign = submit(other, bearer(saveMember(MemberType.FAN)));
        long revision = revision(project);
        resolve(admin, "PROJECT", project, List.of(report), "NO_ISSUE", null, revision - 1, null, 409);
        resolve(admin, "PROJECT", project, List.of(foreign), "NO_ISSUE", null, revision, null, 409);
        resolve(admin, "PROJECT", project, List.of(report, report), "NO_ISSUE", null, revision, null, 400);
        for (String action : List.of("WARN_ARTIST", "TAKE_DOWN_PROJECT")) resolve(admin, "PROJECT", project, List.of(report), action, " ", revision, null, 400);
        resolve(admin, "PROJECT", project, List.of(report), "HIDE_CONTENT", null, revision, null, 409);
        assertThat(revision(project)).isEqualTo(revision);
        assertThat(sqlString("select status from reports where id = ?", report)).isEqualTo("RECEIVED");
    }

    @Test
    void identicalWarningsReuseResultAndKeyConflictDoesNotWarnAgain() throws Exception {
        long project = saveProject("RECRUITING", 0);
        String admin = admin();
        long report = submit(project, bearer(saveMember(MemberType.FAN))), version = revision(project);
        var first = resolve(admin, "PROJECT", project, List.of(report), "WARN_ARTIST", "저작권 확인", version, "warning-key-" + project, 200);
        var second = resolve(admin, "PROJECT", project, List.of(report), "WARN_ARTIST", "저작권 확인", version, "warning-key-" + project, 200);
        var withoutKey = resolve(admin, "PROJECT", project, List.of(report), "WARN_ARTIST", "저작권 확인", version, null, 200);
        assertThat(second).isEqualTo(first);
        assertThat(withoutKey).isEqualTo(first);
        resolve(admin, "PROJECT", project, List.of(report), "WARN_ARTIST", "다른 사유", version, "warning-key-" + project, 409);
        assertThat(jdbc.queryForObject("select a.warning_count from artists a join projects p on p.artist_id=a.id where p.id=?", Integer.class, project)).isEqualTo(1);
    }

    @Test
    void thirdWarningRevokesAndTakesDownOnlyOngoingProjectsPreservingPayments() throws Exception {
        long project = saveProject("RECRUITING", 0);
        long artist = artistId(project);
        List<Long> extra = new ArrayList<>();
        for (String state : List.of("PAYMENT", "PRODUCTION", "SHIPPED", "FAILED")) extra.add(copyProject(project, state));
        var participant = saveMember(MemberType.FAN);
        long ticket = paidTicket(extra.get(1), participant, "JP", 1, "PRODUCTION");
        String admin = admin();
        JsonNode last = null;
        for (int warning = 1; warning <= 3; warning++) {
            long report = submit(project, bearer(saveMember(MemberType.FAN)));
            last = resolve(admin, "PROJECT", project, List.of(report), "WARN_ARTIST", "확인된 위반 " + warning, revision(project), null, 200);
        }
        assertThat(jdbc.queryForObject("select warning_count from artists where id=?", Integer.class, artist)).isEqualTo(3);
        assertThat(jdbc.queryForObject("select is_verified from artists where id=?", Boolean.class, artist)).isFalse();
        assertThat(sqlString("select m.artist_status from members m join artists a on a.member_id=m.id where a.id=?", artist)).isEqualTo("REVOKED");
        for (long id : List.of(project, extra.get(0), extra.get(1))) {
            assertThat(sqlString("select status from projects where id=?", id)).isEqualTo("TAKEN_DOWN");
        }
        // 결제가 없는 배는 환불 없음, 제작 중 PAID 결제가 있는 배는 카드 자동 환불 진행.
        assertThat(sqlString("select status from moderation_refund_work where project_id=?", project)).isEqualTo("NO_REFUND");
        assertThat(sqlString("select status from moderation_refund_work where project_id=?", extra.get(1))).isEqualTo("IN_PROGRESS");
        assertThat(sqlString("select status from projects where id=?", extra.get(2))).isEqualTo("SHIPPED");
        assertThat(sqlString("select status from projects where id=?", extra.get(3))).isEqualTo("FAILED");
        assertThat(sqlString("select status from payments where participation_id=?", ticket)).isEqualTo("PAID");
        assertThat(sqlString("select status from participations where id=?", ticket)).isEqualTo("PRODUCTION");
        assertThat(sqlString("select refund_summary from operation_audit_logs where id=?", last.get("auditLogId").asLong())).contains("IN_PROGRESS");
        assertThat(jdbc.queryForObject("select count(*) from notifications where member_id=?", Long.class, participant.getId())).isEqualTo(1);
        mvc.perform(get(PROJECTS + "/" + project)).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("TAKEN_DOWN"));
    }

    @Test
    void directArtistRevocationUsesSameCascadeAndLeavesReportHistory() throws Exception {
        long project = saveProject("PAYMENT", 0), artist = artistId(project);
        long report = seed(ReportTargetType.ARTIST, artist, artist, "작가 신고");
        String admin = admin();
        long version = targets.findByTargetTypeAndTargetId(ReportTargetType.ARTIST, artist).orElseThrow().getRevision();
        resolve(admin, "ARTIST", artist, List.of(report), "REVOKE_VERIFICATION", null, version, null, 200);
        assertThat(sqlString("select status from projects where id=?", project)).isEqualTo("TAKEN_DOWN");
        mvc.perform(get(ADMIN + "/ARTIST/" + artist).header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reports[0].status").value("PROCESSED"))
                .andExpect(jsonPath("$.data.artist.verified").value(false));
    }

    @Test
    void takedownRequiresOngoingProjectAndStoresPendingRefundExactlyOnce() throws Exception {
        String admin = admin();
        long project = saveProject("PRODUCTION", 0);
        long report = submit(project, bearer(saveMember(MemberType.FAN))), version = revision(project);
        var first = resolve(admin, "PROJECT", project, List.of(report), "TAKE_DOWN_PROJECT", "운영 확인", version, null, 200);
        assertThat(resolve(admin, "PROJECT", project, List.of(report), "TAKE_DOWN_PROJECT", "운영 확인", version, null, 200)).isEqualTo(first);
        assertThat(jdbc.queryForObject("select count(*) from moderation_refund_work where project_id=?", Long.class, project)).isEqualTo(1);
        long shipped = saveProject("SHIPPED", 0), shippedReport = submit(shipped, bearer(saveMember(MemberType.FAN)));
        resolve(admin, "PROJECT", shipped, List.of(shippedReport), "TAKE_DOWN_PROJECT", "확인", revision(shipped), null, 409);
    }

    @Test
    void concurrentSubmissionsPersistOnlyOnePendingReport() throws Exception {
        long project = saveProject("RECRUITING", 0);
        String fan = bearer(saveMember(MemberType.FAN));
        try (var executor = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            Callable<Integer> task = () -> { gate.await(); return mvc.perform(post("/api/v1/reports").header("Authorization", fan)
                    .contentType(MediaType.APPLICATION_JSON).content(submission(project))).andReturn().getResponse().getStatus(); };
            var one = executor.submit(task); var two = executor.submit(task); gate.countDown();
            assertThat(List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(201, 409);
        }
    }

    @Test
    void concurrentIdenticalWarningRequestsReturnSameAuditAndIncrementOnce() throws Exception {
        long project = saveProject("RECRUITING", 0);
        String admin = admin();
        long report = submit(project, bearer(saveMember(MemberType.FAN))), version = revision(project);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            Callable<JsonNode> task = () -> { gate.await(); return resolve(admin, "PROJECT", project, List.of(report), "WARN_ARTIST", "동시 경고", version, null, 200); };
            var one = executor.submit(task); var two = executor.submit(task); gate.countDown();
            assertThat(one.get(15, TimeUnit.SECONDS)).isEqualTo(two.get(15, TimeUnit.SECONDS));
        }
        assertThat(jdbc.queryForObject("select warning_count from artists where id=?", Integer.class, artistId(project))).isEqualTo(1);
    }

}
