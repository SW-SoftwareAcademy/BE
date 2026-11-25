package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.service.MemberSuspensionExpiry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminMemberIntegrationTest extends ReportTestSupport {
    static final String MEMBERS = "/api/v1/admin/members";
    @Autowired MemberSuspensionExpiry expiry;

    @Test
    void listFiltersSearchesAndCountsWithoutAdmins() throws Exception {
        String admin = admin();
        String tag = UUID.randomUUID().toString().substring(0, 6);
        Member fan = saveMember(MemberType.FAN);
        fan.updateNickname("fan" + tag);
        members.saveAndFlush(fan);
        long project = saveProject("RECRUITING", 0);
        long artistMember = jdbc.queryForObject("select a.member_id from artists a join projects p on p.artist_id=a.id where p.id=?",
                Long.class, project);
        jdbc.update("update artists set artist_name=? where member_id=?", "art" + tag, artistMember);
        paidTicket(project, fan, "JP", 900 + new Random().nextInt(9000), "BOARDING");

        JsonNode all = data(mvc.perform(get(MEMBERS).header("Authorization", admin).param("keyword", tag))
                .andExpect(status().isOk()).andReturn());
        assertThat(all.get("content")).hasSize(2);
        assertThat(all.at("/counts/all").asLong()).isGreaterThanOrEqualTo(2);
        JsonNode artistRow = data(mvc.perform(get(MEMBERS).header("Authorization", admin).param("keyword", "ART" + tag)
                .param("memberType", "ARTIST")).andExpect(status().isOk()).andReturn()).get("content").get(0);
        assertThat(artistRow.get("memberType").asText()).isEqualTo("ARTIST");
        assertThat(artistRow.get("artistName").asText()).isEqualTo("art" + tag);
        assertThat(artistRow.get("activeProjectCount").asLong()).isEqualTo(1);
        assertThat(artistRow.get("verified").asBoolean()).isTrue();
        JsonNode fanRow = data(mvc.perform(get(MEMBERS).header("Authorization", admin).param("keyword", "fan" + tag)
                .param("memberType", "FAN")).andExpect(status().isOk()).andReturn()).get("content").get(0);
        assertThat(fanRow.get("participationCount").asLong()).isEqualTo(1);
        assertThat(fanRow.get("activeProjectCount").isNull()).isTrue();
        assertThat(data(mvc.perform(get(MEMBERS).header("Authorization", admin).param("keyword", tag).param("memberType", "ARTIST"))
                .andReturn()).get("content")).hasSize(1);
        // 관리자 계정과 와일드카드 문자는 검색 결과에 섞이지 않는다.
        assertThat(data(mvc.perform(get(MEMBERS).header("Authorization", admin).param("keyword", "%")).andReturn())
                .get("content").findValues("memberId")).allSatisfy(id -> assertThat(id.asLong()).isNotEqualTo(adminId(admin)));
        mvc.perform(get(MEMBERS).header("Authorization", admin).param("memberType", "ADMIN")).andExpect(status().isBadRequest());
        mvc.perform(get(MEMBERS).header("Authorization", bearer(fan))).andExpect(status().isForbidden());
        mvc.perform(get(MEMBERS)).andExpect(status().isUnauthorized());
    }

    @Test
    void detailShowsActivityPaymentsAndHidesAdmins() throws Exception {
        String admin = admin();
        long project = saveProject("PRODUCTION", 0);
        jdbc.update("update projects set expected_shipping_date=? where id=?", java.time.LocalDate.now().minusDays(3), project);
        long artistMember = jdbc.queryForObject("select a.member_id from artists a join projects p on p.artist_id=a.id where p.id=?",
                Long.class, project);
        Member fan = saveMember(MemberType.FAN);
        long ticket = ticketWithPayment(project, fan, "JP", 3100 + new Random().nextInt(900), "PAYMENT_PENDING", "FAILED");
        jdbc.update("update payments set last_failure_message=?, last_failed_at=? where participation_id=?", "카드 한도", CREATED_AT, ticket);

        JsonNode artist = data(mvc.perform(get(MEMBERS + "/" + artistMember).header("Authorization", admin))
                .andExpect(status().isOk()).andReturn());
        assertThat(artist.get("memberType").asText()).isEqualTo("ARTIST");
        assertThat(artist.at("/summary/activeProjectCount").asLong()).isEqualTo(1);
        assertThat(artist.at("/artist/activeProjects/0/shippingDelayed").asBoolean()).isTrue();
        assertThat(artist.at("/artist/performance/schedulePositiveRate").isNull()).isTrue();
        assertThat(artist.get("receivedReportCount").isNull()).isTrue();
        assertThat(artist.get("version").asLong()).isZero();

        JsonNode fanDetail = data(mvc.perform(get(MEMBERS + "/" + fan.getId()).header("Authorization", admin))
                .andExpect(status().isOk()).andReturn());
        assertThat(fanDetail.get("artist").isNull()).isTrue();
        assertThat(fanDetail.at("/summary/activeProjectCount").isNull()).isTrue();
        assertThat(fanDetail.at("/summary/participationCount").asLong()).isEqualTo(1);
        assertThat(fanDetail.at("/summary/paymentFailureCount").asLong()).isEqualTo(1);
        assertThat(fanDetail.at("/latestPaymentFailure/reason").asText()).isEqualTo("카드 한도");
        assertThat(fanDetail.at("/latestPaymentFailure/projectId").asLong()).isEqualTo(project);
        assertThat(fanDetail.get("email").asText()).isEqualTo(fan.getEmail());

        mvc.perform(get(MEMBERS + "/" + adminId(admin)).header("Authorization", admin)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEMBER404_50"));
        mvc.perform(get(MEMBERS + "/999999999").header("Authorization", admin)).andExpect(status().isNotFound());
    }

    @Test
    void suspensionBlocksSessionsNotifiesAndIsIdempotent() throws Exception {
        String admin = admin();
        Member fan = saveMember(MemberType.FAN);
        String fanToken = bearer(fan);
        mvc.perform(get("/api/v1/members/me").header("Authorization", fanToken)).andExpect(status().isOk());

        mvc.perform(suspend(admin, fan.getId(), "DAYS_30", "발송 지연과 연락 두절이 반복돼요.", 5, null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER409_50"));
        JsonNode result = data(mvc.perform(suspend(admin, fan.getId(), "DAYS_30", " 발송 지연과 연락 두절이 반복돼요. ", 0, "key-1"))
                .andExpect(status().isOk()).andReturn());
        assertThat(result.get("status").asText()).isEqualTo("SUSPENDED");
        LocalDateTime until = LocalDateTime.parse(result.get("suspendedUntil").asText());
        assertThat(until).isBetween(LocalDateTime.now().plusDays(29), LocalDateTime.now().plusDays(31));
        assertThat(result.at("/delivery/inApp").asText()).isEqualTo("STORED");
        assertThat(result.at("/delivery/email").asText()).isIn("QUEUED", "SENT", "FAILED");
        long audit = result.get("auditLogId").asLong();

        // 같은 키·같은 요청은 같은 결과, 키를 다른 요청에 쓰면 409
        JsonNode replay = data(mvc.perform(suspend(admin, fan.getId(), "DAYS_30", "발송 지연과 연락 두절이 반복돼요.", 0, "key-1"))
                .andExpect(status().isOk()).andReturn());
        assertThat(replay.get("auditLogId").asLong()).isEqualTo(audit);
        mvc.perform(suspend(admin, fan.getId(), "DAYS_7", "다른 요청", 0, "key-1")).andExpect(status().isConflict());
        mvc.perform(suspend(admin, fan.getId(), "DAYS_7", "이미 정지", 1, null)).andExpect(status().isConflict());

        mvc.perform(get("/api/v1/members/me").header("Authorization", fanToken)).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("select active_session_id from members where id=?", String.class, fan.getId())).isNull();
        assertThat(jdbc.queryForObject("select count(*) from notifications where member_id=? and notification_type='ACCOUNT_NOTICE'",
                Long.class, fan.getId())).isEqualTo(1);
        assertThat(sqlString("select body from notifications where member_id=? and notification_type='ACCOUNT_NOTICE'", fan.getId()))
                .contains("발송 지연과 연락 두절이 반복돼요.");
        assertThat(jdbc.queryForObject("select count(*) from operation_emails where member_id=? and purpose='MEMBER_SUSPENSION'",
                Long.class, fan.getId())).isEqualTo(1);
        assertThat(sqlString("select action_type from operation_audit_logs where id=?", audit)).isEqualTo("MEMBER_SUSPENDED");
        assertThat(sqlString("select category from operation_audit_logs where id=?", audit)).isEqualTo("MEMBER");

        JsonNode detail = data(mvc.perform(get(MEMBERS + "/" + fan.getId()).header("Authorization", admin)).andReturn());
        assertThat(detail.get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(detail.get("version").asLong()).isEqualTo(1);
        assertThat(detail.at("/sanctions/0/type").asText()).isEqualTo("SUSPENSION");
        assertThat(detail.at("/sanctions/0/duration").asText()).isEqualTo("DAYS_30");
        assertThat(data(mvc.perform(get(MEMBERS).header("Authorization", admin).param("keyword", fan.getNickname())
                .param("sanctionedOnly", "true")).andReturn()).get("content")).hasSize(1);

        assertThatThrows(() -> sessions.create(members.findById(fan.getId()).orElseThrow()));
    }

    @Test
    void indefiniteSuspensionLiftAndWithdrawnGuard() throws Exception {
        String admin = admin();
        Member fan = saveMember(MemberType.FAN);
        JsonNode result = data(mvc.perform(suspend(admin, fan.getId(), "INDEFINITE", "운영 정책 위반", 0, null))
                .andExpect(status().isOk()).andReturn());
        assertThat(result.get("suspendedUntil").isNull()).isTrue();
        mvc.perform(lift(admin, fan.getId(), 0)).andExpect(status().isConflict());
        JsonNode lifted = data(mvc.perform(lift(admin, fan.getId(), 1)).andExpect(status().isOk()).andReturn());
        assertThat(lifted.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(lifted.get("suspendedUntil").isNull()).isTrue();
        mvc.perform(lift(admin, fan.getId(), 2)).andExpect(status().isConflict());
        String fresh = bearer(members.findById(fan.getId()).orElseThrow());
        mvc.perform(get("/api/v1/members/me").header("Authorization", fresh)).andExpect(status().isOk());
        assertThat(data(mvc.perform(get(MEMBERS + "/" + fan.getId()).header("Authorization", admin)).andReturn())
                .at("/sanctions/0/type").asText()).isEqualTo("SUSPENSION_LIFTED");

        Member withdrawn = saveMember(MemberType.FAN);
        withdrawn.withdraw();
        members.saveAndFlush(withdrawn);
        mvc.perform(suspend(admin, withdrawn.getId(), "DAYS_7", "탈퇴 회원", 0, null)).andExpect(status().isConflict());
        mvc.perform(suspend(admin, adminId(admin), "DAYS_7", "관리자", 0, null)).andExpect(status().isNotFound());
        mvc.perform(post(MEMBERS + "/" + fan.getId() + "/suspension").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"duration\":\"DAYS_1\",\"reason\":\"x\",\"expectedVersion\":2}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(MEMBERS + "/" + fan.getId() + "/suspension").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("duration", "DAYS_7",
                        "reason", "가".repeat(501), "expectedVersion", 2)))).andExpect(status().isBadRequest());
    }

    @Test
    void expiredSuspensionIsRestoredAtLoginAndBySchedule() throws Exception {
        String admin = admin();
        Member first = saveMember(MemberType.FAN);
        Member second = saveMember(MemberType.FAN);
        mvc.perform(suspend(admin, first.getId(), "DAYS_7", "기간 만료 확인", 0, null)).andExpect(status().isOk());
        mvc.perform(suspend(admin, second.getId(), "DAYS_7", "기간 만료 확인", 0, null)).andExpect(status().isOk());
        jdbc.update("update members set suspended_until=? where id in (?,?)", LocalDateTime.now().minusDays(10), first.getId(), second.getId());

        String token = bearer(members.findById(first.getId()).orElseThrow());
        mvc.perform(get("/api/v1/members/me").header("Authorization", token)).andExpect(status().isOk());
        expiry.restoreExpired();
        assertThat(sqlString("select status from members where id=?", second.getId())).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select count(*) from member_sanctions where member_id in (?,?) and sanction_type='SUSPENSION_EXPIRED'",
                Long.class, first.getId(), second.getId())).isEqualTo(2);
        assertThat(data(mvc.perform(get(MEMBERS + "/" + first.getId()).header("Authorization", admin)).andReturn())
                .at("/sanctions/0/actor").asText()).isEqualTo("SYSTEM");
    }

    @Test
    void memosAppendIdempotentlyAndStayAdminOnly() throws Exception {
        String admin = admin();
        Member fan = saveMember(MemberType.FAN);
        JsonNode memo = data(mvc.perform(memo(admin, fan.getId(), "48시간 뒤 다시 확인", "memo-1")).andExpect(status().isCreated()).andReturn());
        assertThat(memo.get("createdBy").asLong()).isEqualTo(adminId(admin));
        assertThat(data(mvc.perform(memo(admin, fan.getId(), "48시간 뒤 다시 확인", "memo-1")).andExpect(status().isCreated()).andReturn())
                .get("memoId").asLong()).isEqualTo(memo.get("memoId").asLong());
        mvc.perform(memo(admin, fan.getId(), "다른 내용", "memo-1")).andExpect(status().isConflict());
        mvc.perform(memo(admin, fan.getId(), "두 번째 메모", null)).andExpect(status().isCreated());
        mvc.perform(memo(admin, fan.getId(), " ", null)).andExpect(status().isBadRequest());
        mvc.perform(memo(admin, 999999999L, "없음", null)).andExpect(status().isNotFound());
        JsonNode detail = data(mvc.perform(get(MEMBERS + "/" + fan.getId()).header("Authorization", admin)).andReturn());
        assertThat(detail.get("adminMemos")).hasSize(2);
        assertThat(detail.at("/adminMemos/0/content").asText()).isEqualTo("두 번째 메모");
        mvc.perform(get("/api/v1/members/me").header("Authorization", bearer(fan)))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("48시간 뒤 다시 확인"))));
    }

    @Test
    void concurrentSuspensionsApplyOnce() throws Exception {
        String admin = admin();
        String other = admin();
        Member fan = saveMember(MemberType.FAN);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            var start = new CountDownLatch(1);
            List<Future<Integer>> calls = new ArrayList<>();
            for (String token : List.of(admin, other)) {
                calls.add(pool.submit(() -> {
                    start.await();
                    return mvc.perform(suspend(token, fan.getId(), "DAYS_7", "동시 정지", 0, null)).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (var call : calls) statuses.add(call.get(30, TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("select count(*) from member_sanctions where member_id=?", Long.class, fan.getId())).isEqualTo(1);
        assertThat(members.findById(fan.getId()).orElseThrow().getStatus()).isEqualTo(MemberStatus.SUSPENDED);
    }

    private MockHttpServletRequestBuilder suspend(String admin, long member, String duration, String reason, long version, String key)
            throws Exception {
        var request = post(MEMBERS + "/" + member + "/suspension").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("duration", duration, "reason", reason, "expectedVersion", version)));
        return key == null ? request : request.header("Idempotency-Key", key);
    }

    private MockHttpServletRequestBuilder lift(String admin, long member, long version) throws Exception {
        return delete(MEMBERS + "/" + member + "/suspension").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("expectedVersion", version)));
    }

    private MockHttpServletRequestBuilder memo(String admin, long member, String content, String key) throws Exception {
        var request = post(MEMBERS + "/" + member + "/memos").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("content", content)));
        return key == null ? request : request.header("Idempotency-Key", key);
    }

    private long adminId(String token) throws Exception {
        return jwt.parse(token.substring("Bearer ".length())).memberId();
    }

    private static void assertThatThrows(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        org.assertj.core.api.Assertions.assertThatThrownBy(call).isInstanceOf(com.jogakbo.global.exception.CustomException.class);
    }

    @Autowired com.jogakbo.security.jwt.JwtTokenProvider jwt;
}
