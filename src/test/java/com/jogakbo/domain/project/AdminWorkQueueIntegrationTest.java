package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.report.entity.ReportTargetType;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminWorkQueueIntegrationTest extends ReportTestSupport {
    static final String QUEUE = "/api/v1/admin/work-queue";

    @Test
    void queueAggregatesPendingWorkOldestFirstWithSnooze() throws Exception {
        String admin = admin();
        mvc.perform(get(QUEUE).header("Authorization", bearer(saveMember(MemberType.FAN)))).andExpect(status().isForbidden());
        JsonNode before = data(mvc.perform(get(QUEUE).header("Authorization", admin)).andExpect(status().isOk()).andReturn());
        assertThat(before.at("/counts/settlements").isNumber()).isTrue();
        assertThat(before.at("/counts/supportInquiries").isNumber()).isTrue();
        assertThat(before.get("unavailableCounts").isEmpty()).isTrue();

        Member applicant = saveMember(MemberType.FAN);
        long application = request(applicant, "APPLICATION", "신청작가", LocalDateTime.of(2020, 1, 1, 9, 0));
        long change = request(saveMember(MemberType.FAN), "NAME_CHANGE", "새활동명", LocalDateTime.now().minusHours(1));
        long reported = saveProject("RECRUITING", 0);
        long report = seed(ReportTargetType.PROJECT, reported, artistId(reported), "신고된 키링");
        long paymentProject = saveProject("PRODUCTION", 0);
        long ticket = ticketWithPayment(paymentProject, saveMember(MemberType.FAN), "JP", 5100, "PAYMENT_PENDING", "WAITING");
        jdbc.update("update payments set last_failure_code='CARD_APPROVAL_REVIEW', last_failed_at=? where participation_id=?",
                LocalDateTime.now().minusMinutes(5), ticket);
        long delayed = saveProject("PRODUCTION", 0);
        jdbc.update("update projects set expected_shipping_date=? where id=?", LocalDate.now().minusDays(3), delayed);
        long takenDown = saveProject("RECRUITING", 0);
        // 환불 정책 확정 전에 내려간 옛 작업(POLICY_PENDING)은 그대로 처리 대기에 남는다.
        mvc.perform(post("/api/v1/admin/projects/" + takenDown + "/takedown").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("reason", "내림", "expectedVersion", version(takenDown)))))
                .andExpect(status().isOk());
        jdbc.update("update moderation_refund_work set status='POLICY_PENDING' where project_id=?", takenDown);

        JsonNode after = data(mvc.perform(get(QUEUE).header("Authorization", admin)).andExpect(status().isOk()).andReturn());
        assertThat(delta(before, after, "applications")).isEqualTo(1);
        assertThat(delta(before, after, "changes")).isEqualTo(1);
        assertThat(delta(before, after, "reports")).isEqualTo(1);
        assertThat(delta(before, after, "paymentIssues")).isEqualTo(1);
        assertThat(delta(before, after, "refundPolicyPending")).isEqualTo(1);
        assertThat(delta(before, after, "projectWarnings")).isEqualTo(1);

        List<JsonNode> items = allItems(admin);
        assertThat(after.at("/pageInfo/totalElements").asLong()).isEqualTo(items.size());
        assertThat(items.getFirst().get("type").asText()).isEqualTo("ARTIST_APPLICATION");
        assertThat(items.getFirst().get("targetId").asLong()).isEqualTo(application);
        assertThat(items.getFirst().get("title").asText()).contains("신청작가");
        assertThat(items.getFirst().get("ageSeconds").asLong()).isGreaterThan(86_400L * 365);
        for (int i = 1; i < items.size(); i++) {
            assertThat(items.get(i).get("receivedAt").asText()).isGreaterThanOrEqualTo(items.get(i - 1).get("receivedAt").asText());
        }
        assertThat(find(items, "ARTIST_CHANGE", change).get("subType").asText()).isEqualTo("NAME_CHANGE");
        assertThat(find(items, "REPORT", reported).get("subType").asText()).isEqualTo("PROJECT");
        assertThat(find(items, "PROJECT_WARNING", delayed).get("subType").asText()).isEqualTo("SHIPPING_DELAY");
        assertThat(find(items, "REFUND_POLICY_PENDING", takenDown)).isNotNull();
        assertThat(after.at("/counts/refundActions").asLong()).isGreaterThanOrEqualTo(0);
        long paymentId = jdbc.queryForObject("select id from payments where participation_id=?", Long.class, ticket);
        assertThat(find(items, "PAYMENT_ISSUE", paymentId).get("subType").asText()).isEqualTo("CARD_APPROVAL_REVIEW");

        // F3: 작가에게 발송 지연 알림을 보낸 뒤 48시간 재확인 전에는 주의에서 빠지고, 재확인 시각이 지나면 다시 뜬다.
        JsonNode notice = data(mvc.perform(post("/api/v1/admin/projects/" + delayed + "/artist-notifications").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("type", "SHIPMENT_DELAY",
                        "content", "송장을 입력해 주세요.", "expectedVersion", version(delayed))))).andExpect(status().isCreated()).andReturn());
        JsonNode snoozed = data(mvc.perform(get(QUEUE).header("Authorization", admin)).andReturn());
        assertThat(delta(after, snoozed, "projectWarnings")).isEqualTo(-1);
        assertThat(find(allItems(admin), "PROJECT_WARNING", delayed)).isNull();
        jdbc.update("update artist_operation_notices set follow_up_due_at=? where id=?", LocalDateTime.now().minusHours(1),
                notice.get("noticeId").asLong());
        assertThat(find(allItems(admin), "PROJECT_WARNING", delayed)).isNotNull();

        JsonNode paged = data(mvc.perform(get(QUEUE).header("Authorization", admin).param("size", "1")).andReturn());
        assertThat(paged.get("content")).hasSize(1);
        mvc.perform(get(QUEUE).header("Authorization", admin).param("size", "101")).andExpect(status().isBadRequest());
        // 같은 H2를 쓰는 다른 관리자 목록 테스트의 대기 건수에 영향을 주지 않도록 대기 원본을 정리한다.
        jdbc.update("delete from artist_requests where id in (?, ?)", application, change);
        jdbc.update("delete from reports where id = ?", report);
    }

    private long request(Member member, String type, String name, LocalDateTime createdAt) {
        jdbc.update("""
                insert into artist_requests (member_id, request_type, status, version, artist_name, verification_checked, created_at)
                values (?, ?, 'PENDING', 0, ?, false, ?)
                """, member.getId(), type, name, createdAt);
        return jdbc.queryForObject("select max(id) from artist_requests where member_id=?", Long.class, member.getId());
    }

    private List<JsonNode> allItems(String admin) throws Exception {
        List<JsonNode> items = new ArrayList<>();
        for (int page = 0; ; page++) {
            JsonNode data = data(mvc.perform(get(QUEUE).header("Authorization", admin).param("page", String.valueOf(page))
                    .param("size", "100")).andReturn());
            data.get("content").forEach(items::add);
            if (page + 1 >= data.at("/pageInfo/totalPages").asInt()) return items;
        }
    }

    private static JsonNode find(List<JsonNode> items, String type, long id) {
        return items.stream().filter(item -> item.get("type").asText().equals(type) && item.get("targetId").asLong() == id)
                .findFirst().orElse(null);
    }

    private static long delta(JsonNode before, JsonNode after, String field) {
        return after.at("/counts/" + field).asLong() - before.at("/counts/" + field).asLong();
    }
}
