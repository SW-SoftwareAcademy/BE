package com.jogakbo.domain.project;

import com.jogakbo.domain.common.entity.OperationAuditLog;
import com.jogakbo.domain.common.repository.OperationAuditLogRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:operation_audits;MODE=MySQL;DB_CLOSE_DELAY=-1}")
class OperationAuditIntegrationTest extends ProjectLifecycleTestSupport {
    private static final String LOGS = "/api/v1/admin/audit-logs";
    private static final String SETTINGS = "/api/v1/admin/operation-settings";
    @Autowired OperationAuditLogRepository auditLogs;

    @BeforeEach void clean() {
        jdbc.update("DELETE FROM operation_audit_logs");
        jdbc.update("DELETE FROM project_shipping_policies");
    }

    @Test
    void readsRealSettingChangesWithActorAndBeforeAfterSnapshotsWithoutPrivateData() throws Exception {
        Member actor = admin();
        String auth = bearer(actor);
        mvc.perform(patch(SETTINGS + "/shipping").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("expectedVersion", 0, "countries", List.of(Map.of(
                        "countryCode", "JP", "tiers", List.of(Map.of("fromQuantity", 1, "feePerUnit", 3000))))))))
                .andExpect(status().isOk());
        mvc.perform(patch(SETTINGS + "/countries/JP").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":false,\"expectedVersion\":1}")).andExpect(status().isOk());
        long logId = jdbc.queryForObject("SELECT MAX(id) FROM operation_audit_logs", Long.class);
        mvc.perform(get(LOGS).header("Authorization", auth).param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].auditLogId").value(logId))
                .andExpect(jsonPath("$.data.content[0].actor.memberId").value(actor.getId()))
                .andExpect(jsonPath("$.data.content[0].actionType").value("COUNTRY_SUPPORT_CHANGED"));
        String body = mvc.perform(get(LOGS + "/{id}", logId).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.before.version").value(1))
                .andExpect(jsonPath("$.data.after.version").value(2))
                .andExpect(jsonPath("$.data.before.disabledCountries").isEmpty())
                .andExpect(jsonPath("$.data.after.disabledCountries[0]").value("JP"))
                .andExpect(jsonPath("$.data.notificationSummary.participants").value(0))
                .andExpect(jsonPath("$.data.refundSummary").value(nullValue()))
                .andExpect(jsonPath("$.data.reason").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("password", "accessToken", "refreshToken", "email", "billingKey", "accountNumber");
        jdbc.update("UPDATE members SET nickname = 'Changed operator' WHERE id = ?", actor.getId());
        mvc.perform(get(LOGS).header("Authorization", auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].actor.displayName").value(actor.getNickname()));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM operation_audit_logs", Long.class)).isEqualTo(2);
    }

    @Test
    void includesBothDateBoundariesAndSortsEqualTimestampsByDescendingId() throws Exception {
        Member actor = admin();
        String auth = bearer(actor);
        LocalDate day = LocalDate.now(ZoneId.of("Asia/Seoul"));
        long first = log(actor, "SETTINGS", "first", day.atStartOfDay());
        long second = log(actor, "SETTINGS", "second", day.atTime(23, 59, 59));
        long tied = log(actor, "SETTINGS", "third", day.atTime(23, 59, 59));
        log(actor, "SETTINGS", "before", day.minusDays(1).atTime(23, 59, 59));
        log(actor, "SETTINGS", "after", day.plusDays(1).atStartOfDay());
        mvc.perform(get(LOGS).header("Authorization", auth).param("from", day.toString()).param("to", day.toString()).param("size", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[0].auditLogId").value(tied))
                .andExpect(jsonPath("$.data.content[1].auditLogId").value(second));
        mvc.perform(get(LOGS).header("Authorization", auth).param("from", day.toString()).param("to", day.toString())
                        .param("size", "2").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].auditLogId").value(first));
    }

    @Test
    void searchesLiteralKeywordsAndStoredActorNamesAndFiltersCategories() throws Exception {
        Member actor = admin();
        String auth = bearer(actor);
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        long percent = log(actor, "SETTINGS", "JP 100% policy", now);
        log(actor, "SETTINGS", "JP ordinary policy", now);
        log(actor, "REPORT", "JP report fixture", now);
        mvc.perform(get(LOGS).header("Authorization", auth).param("keyword", "%"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].auditLogId").value(percent));
        mvc.perform(get(LOGS).header("Authorization", auth).param("keyword", actor.getNickname()).param("category", "SETTINGS"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(2));
        mvc.perform(get(LOGS).header("Authorization", auth).param("category", "REPORT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));
    }

    @Test
    void defaultsToTheLastSevenSeoulDaysAndReturnsAnEmptyPageForNoMatches() throws Exception {
        Member actor = admin();
        String auth = bearer(actor);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        log(actor, "SETTINGS", "in period", today.minusDays(6).atStartOfDay());
        log(actor, "SETTINGS", "old", today.minusDays(7).atTime(23, 59, 59));
        mvc.perform(get(LOGS).header("Authorization", auth)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));
        mvc.perform(get(LOGS).header("Authorization", auth).param("category", "SUPPORT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(0))
                .andExpect(jsonPath("$.data.pageInfo.totalPages").value(0));
    }

    @Test
    void validatesFiltersDatesPagingIdsAndMissingRecords() throws Exception {
        String auth = bearer(admin());
        for (var input : List.of(Map.of("from", "2026-11-25", "to", "2026-11-24"), Map.of("from", "2026-99-99"),
                Map.of("to", "invalid"), Map.of("category", "UNKNOWN"), Map.of("page", "-1"), Map.of("size", "101"),
                Map.of("keyword", "a".repeat(101)))) {
            var req = get(LOGS).header("Authorization", auth);
            input.forEach(req::param);
            mvc.perform(req).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        }
        for (String id : List.of("0", "-1", "abc", "999999999999999999999999"))
            mvc.perform(get(LOGS + "/" + id).header("Authorization", auth)).andExpect(status().isBadRequest());
        mvc.perform(get(LOGS + "/999999999").header("Authorization", auth)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("OPERATION404_50"));
    }

    @Test
    void keepsListDetailAndWritesPrivateAndDocumentsRequiredAuthentication() throws Exception {
        for (String path : List.of(LOGS, LOGS + "/1")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
            mvc.perform(get(path).header("Authorization", bearer(saveMember(MemberType.FAN)))).andExpect(status().isForbidden());
            mvc.perform(get(path).header("Authorization", bearer(saveMember(MemberType.ARTIST)))).andExpect(status().isForbidden());
            mvc.perform(delete(path)).andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.security[0]['Bearer Authentication']").exists())
                .andExpect(jsonPath("$.paths['" + LOGS + "'].get.responses['403']").exists())
                .andExpect(jsonPath("$.paths['" + LOGS + "/{auditLogId}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.components.schemas.AdminAuditLogDetail.properties.before").exists());
    }

    private Member admin() {
        Member actor = saveMember(MemberType.FAN);
        ReflectionTestUtils.setField(actor, "role", MemberRole.ADMIN);
        return members.saveAndFlush(actor);
    }
    private long log(Member actor, String category, String title, LocalDateTime time) {
        var log = OperationAuditLog.settings("ISOLATED_FIXTURE", 1L, title, actor.getId(), actor.getNickname(),
                "Isolated test summary", Map.of(), Map.of());
        ReflectionTestUtils.setField(log, "category", category);
        ReflectionTestUtils.setField(log, "occurredAt", time);
        // Use the application's Hibernate JDBC timezone conversion on both writes and reads.
        return auditLogs.save(log).getId();
    }
}
