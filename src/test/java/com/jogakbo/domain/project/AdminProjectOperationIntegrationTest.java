package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.report.entity.ReportTargetType;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminProjectOperationIntegrationTest extends ReportTestSupport {
    static final String ADMIN_PROJECTS = "/api/v1/admin/projects/";

    @Test
    void takedownBlocksProjectNotifiesAndKeepsRecords() throws Exception {
        String admin = admin();
        long project = saveProject("RECRUITING", 0);
        Member fan = saveMember(MemberType.FAN);
        paidTicket(project, fan, "JP", 4100, "BOARDING");
        long reportId = seed(ReportTargetType.PROJECT, project, artistId(project), "테스트 키링");
        long staleRevision = revision(project);
        long artistMember = artistMember(project);

        mvc.perform(takedown(admin, project, "발송 지연 후 연락이 닿지 않아요.", version(project) + 1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROJECT409_50"));
        JsonNode result = data(mvc.perform(takedown(admin, project, " 발송 지연 후 연락이 닿지 않아요. ", version(project)))
                .andExpect(status().isOk()).andReturn());
        assertThat(result.get("status").asText()).isEqualTo("TAKEN_DOWN");
        // 발송 전 나라(JP)의 PAID 결제 1건이 카드 자동 환불 대상이 된다. PG 취소는 커밋 뒤 처리기가 한다.
        assertThat(result.get("refundBatchStatus").asText()).isEqualTo("IN_PROGRESS");
        assertThat(result.get("refundablePaymentCount").asInt()).isEqualTo(1);
        assertThat(sqlString("select status from payment_refunds where project_id=?", project)).isEqualTo("PENDING");
        long audit = result.get("auditLogId").asLong();

        assertThat(sqlString("select status from projects where id=?", project)).isEqualTo("TAKEN_DOWN");
        assertThat(jdbc.queryForObject("select count(*) from moderation_refund_work where project_id=?", Long.class, project)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from participations where project_id=?", Long.class, project)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from payments p join participations t on t.id=p.participation_id where t.project_id=?",
                Long.class, project)).isEqualTo(1);
        assertThat(notifications(fan.getId())).isEqualTo(1);
        assertThat(notifications(artistMember)).isEqualTo(1);
        assertThat(sqlString("select body from notifications where member_id=?", artistMember)).contains("발송 지연 후 연락이 닿지 않아요.");
        assertThat(sqlString("select category from operation_audit_logs where id=?", audit)).isEqualTo("PROJECT");
        assertThat(sqlString("select reason from operation_audit_logs where id=?", audit)).isEqualTo("발송 지연 후 연락이 닿지 않아요.");

        // 다시 요청해도 상태·알림을 바꾸지 않고 같은 결과를 돌려준다.
        JsonNode again = data(mvc.perform(takedown(admin, project, "다른 사유", 0)).andExpect(status().isOk()).andReturn());
        assertThat(again.get("auditLogId").asLong()).isEqualTo(audit);
        assertThat(notifications(fan.getId())).isEqualTo(1);

        // 신고 화면의 오래된 버전으로는 처리할 수 없다.
        assertThat(revision(project)).isGreaterThan(staleRevision);
        resolve(admin, "PROJECT", project, List.of(reportId), "NO_ISSUE", null, staleRevision, null, 409);
        mvc.perform(get(PROJECTS + "/" + project)).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("TAKEN_DOWN"));
    }

    @Test
    void takedownRejectsFinishedMissingAndNonAdmin() throws Exception {
        String admin = admin();
        long shipped = saveProject("SHIPPED", 0);
        mvc.perform(takedown(admin, shipped, "끝난 배", version(shipped))).andExpect(status().isConflict());
        mvc.perform(takedown(admin, 999999999L, "없음", 0)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROJECT404_50"));
        long project = saveProject("PAYMENT", 0);
        mvc.perform(takedown(bearer(saveMember(MemberType.FAN)), project, "권한 없음", version(project))).andExpect(status().isForbidden());
        mvc.perform(takedown(admin, project, " ", version(project))).andExpect(status().isBadRequest());
        mvc.perform(takedown(admin, project, "가".repeat(501), version(project))).andExpect(status().isBadRequest());
        assertThat(sqlString("select status from projects where id=?", project)).isEqualTo("PAYMENT");
    }

    @Test
    void artistNoticeStoresInAppEmailAuditAndFollowUp() throws Exception {
        String admin = admin();
        long project = saveProject("PRODUCTION", 0);
        jdbc.update("update projects set expected_shipping_date=? where id=?", LocalDate.now().minusDays(3), project);
        long artistMember = artistMember(project);

        JsonNode sent = data(mvc.perform(notice(admin, project, "SHIPMENT_DELAY", "미국 배의 발송이 지연됐어요. 송장을 입력해 주세요.",
                version(project), "notice-1")).andExpect(status().isCreated()).andReturn());
        long noticeId = sent.get("noticeId").asLong();
        LocalDateTime sentAt = LocalDateTime.parse(sent.get("sentAt").asText());
        assertThat(LocalDateTime.parse(sent.get("followUpDueAt").asText())).isEqualTo(sentAt.plusHours(48));
        assertThat(sent.get("followUpStatus").asText()).isEqualTo("PENDING");
        assertThat(sent.at("/delivery/inApp").asText()).isEqualTo("STORED");
        assertThat(sent.at("/delivery/email").asText()).isIn("QUEUED", "SENT", "FAILED");
        assertThat(sqlString("select notification_type from notifications where id=?", sent.get("notificationId").asLong()))
                .isEqualTo("OPERATION_NOTICE");
        assertThat(jdbc.queryForObject("select member_id from notifications where id=?", Long.class, sent.get("notificationId").asLong()))
                .isEqualTo(artistMember);
        assertThat(sqlString("select body from notifications where id=?", sent.get("notificationId").asLong()))
                .isEqualTo("미국 배의 발송이 지연됐어요. 송장을 입력해 주세요.");
        assertThat(jdbc.queryForObject("select count(*) from operation_emails where purpose='ARTIST_OPERATION_NOTICE' and source_id=?",
                Long.class, noticeId)).isEqualTo(1);
        assertThat(sqlString("select action_type from operation_audit_logs where id=?", sent.get("auditLogId").asLong()))
                .isEqualTo("ARTIST_NOTIFICATION_SENT");

        JsonNode replay = data(mvc.perform(notice(admin, project, "SHIPMENT_DELAY", "미국 배의 발송이 지연됐어요. 송장을 입력해 주세요.",
                version(project), "notice-1")).andExpect(status().isCreated()).andReturn());
        assertThat(replay.get("noticeId").asLong()).isEqualTo(noticeId);
        mvc.perform(notice(admin, project, "CUSTOM", "다른 내용", version(project), "notice-1")).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("select count(*) from artist_operation_notices where project_id=?", Long.class, project)).isEqualTo(1);

        jdbc.update("update artist_operation_notices set follow_up_due_at=? where id=?", LocalDateTime.now().minusDays(1), noticeId);
        assertThat(data(mvc.perform(notice(admin, project, "SHIPMENT_DELAY", "미국 배의 발송이 지연됐어요. 송장을 입력해 주세요.",
                version(project), "notice-1")).andReturn()).get("followUpStatus").asText()).isEqualTo("DUE");
        jdbc.update("update projects set status='SHIPPED' where id=?", project);
        assertThat(data(mvc.perform(notice(admin, project, "SHIPMENT_DELAY", "미국 배의 발송이 지연됐어요. 송장을 입력해 주세요.",
                version(project), "notice-1")).andReturn()).get("followUpStatus").asText()).isEqualTo("RESOLVED");

        JsonNode custom = data(mvc.perform(notice(admin, project, "CUSTOM", "직접 쓴 안내", version(project), null))
                .andExpect(status().isCreated()).andReturn());
        assertThat(custom.get("followUpDueAt").isNull()).isTrue();
        assertThat(custom.get("followUpStatus").isNull()).isTrue();
    }

    @Test
    void artistNoticeRejectsStaleVersionTakenDownMissingAndSuspendedArtist() throws Exception {
        String admin = admin();
        long project = saveProject("PAYMENT", 0);
        mvc.perform(notice(admin, project, "PAYMENT_SHORTFALL", "결제가 부족해요.", version(project) + 1, null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOTIFICATION409_50"));
        mvc.perform(notice(admin, 999999999L, "CUSTOM", "없음", 0, null)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTIFICATION404_50"));
        mvc.perform(post(ADMIN_PROJECTS + project + "/artist-notifications").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"OTHER\",\"content\":\"x\",\"expectedVersion\":0}"))
                .andExpect(status().isBadRequest());
        mvc.perform(notice(admin, project, "CUSTOM", "가".repeat(501), version(project), null)).andExpect(status().isBadRequest());

        jdbc.update("update members set status='SUSPENDED' where id=?", artistMember(project));
        mvc.perform(notice(admin, project, "CUSTOM", "정지된 작가", version(project), null)).andExpect(status().isConflict());
        jdbc.update("update members set status='ACTIVE' where id=?", artistMember(project));

        mvc.perform(takedown(admin, project, "내림", version(project))).andExpect(status().isOk());
        mvc.perform(notice(admin, project, "CUSTOM", "내려간 배", version(project), null)).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("select count(*) from artist_operation_notices where project_id=?", Long.class, project)).isZero();
    }

    private MockHttpServletRequestBuilder takedown(String token, long project, String reason, long version) throws Exception {
        return post(ADMIN_PROJECTS + project + "/takedown").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("reason", reason, "expectedVersion", version)));
    }

    private MockHttpServletRequestBuilder notice(String token, long project, String type, String content, long version, String key)
            throws Exception {
        var request = post(ADMIN_PROJECTS + project + "/artist-notifications").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("type", type, "content", content, "expectedVersion", version)));
        return key == null ? request : request.header("Idempotency-Key", key);
    }

    private long artistMember(long project) {
        return jdbc.queryForObject("select a.member_id from artists a join projects p on p.artist_id=a.id where p.id=?", Long.class, project);
    }

    private long notifications(long memberId) {
        return jdbc.queryForObject("select count(*) from notifications where member_id=?", Long.class, memberId);
    }
}
