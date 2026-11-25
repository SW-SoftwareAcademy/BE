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

abstract class ReportTestSupport extends ProjectLifecycleTestSupport {
    @Autowired ReportTargetRepository targets;
    @Autowired ReportRepository reports;
    static final String ADMIN = "/api/v1/admin/reports";
    String admin() {
        Member member = saveMember(MemberType.FAN);
        ReflectionTestUtils.setField(member, "role", MemberRole.ADMIN);
        return bearer(members.saveAndFlush(member));
    }
    long submit(long project, String fan) throws Exception {
        return data(mvc.perform(post("/api/v1/reports").header("Authorization", fan).contentType(MediaType.APPLICATION_JSON)
                .content(submission(project))).andExpect(status().isCreated()).andReturn()).get("reportId").asLong();
    }
    String submission(long project) throws Exception {
        return json.writeValueAsString(Map.of("targetType", "PROJECT", "targetId", project, "reason", "OTHER"));
    }
    JsonNode resolve(String admin, String type, long target, List<Long> reports, String action, String reason,
                     long version, String key, int expected) throws Exception {
        var body = new LinkedHashMap<String, Object>();
        body.put("reportIds", reports); body.put("action", action); body.put("reason", reason); body.put("expectedVersion", version);
        var request = post(ADMIN + "/" + type + "/" + target + "/resolution").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (key != null) request.header("Idempotency-Key", key);
        return data(mvc.perform(request).andExpect(status().is(expected)).andReturn());
    }
    JsonNode data(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsString()).get("data"); }
    long revision(long project) { return targets.findByTargetTypeAndTargetId(ReportTargetType.PROJECT, project).orElseThrow().getRevision(); }
    long artistId(long project) { return jdbc.queryForObject("select artist_id from projects where id=?", Long.class, project); }
    String sqlString(String sql, Object... args) { return jdbc.queryForObject(sql, String.class, args); }
    long seed(ReportTargetType type, long id, long artist, String title) {
        var target = new ReportTarget(type, id, artist, title); target.changed(); targets.saveAndFlush(target);
        var fan = saveMember(MemberType.FAN);
        return reports.saveAndFlush(new Report(target, fan.getId(), fan.getNickname(), "OTHER", "관리자 검토 근거")).getId();
    }
    long copyProject(long source, String state) {
        jdbc.update("""
                insert into projects(artist_id,title,goods_type,status,goal_quantity,current_quantity,price_tiers,
                funding_start_at,funding_end_at,duties_included,like_count,created_at,updated_at)
                select artist_id,?,goods_type,?,goal_quantity,current_quantity,price_tiers,funding_start_at,funding_end_at,
                duties_included,like_count,created_at,updated_at from projects where id=?
                """, state + source, state, source);
        return jdbc.queryForObject("select id from projects where title=?", Long.class, state + source);
    }
}
