package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.report.entity.ReportTargetType;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminFeedbackFieldsIntegrationTest extends AppFeedbackTestSupport {
    JsonNode read(String path,String admin) throws Exception {
        return data(mvc.perform(get(path).header("Authorization",admin)).andExpect(status().isOk()).andReturn());
    }

    @Test void 관리자_공동제작_버튼은_상태와_공유_쿨다운을_따른다() throws Exception {
        String admin=admin();
        long production=saveProject("PRODUCTION",0);
        assertThat(read("/api/v1/admin/projects/"+production,admin).get("allowedActions").toString())
                .isEqualTo("[\"TAKE_DOWN\",\"NOTIFY_ARTIST\"]");
        long payment=saveProject("PAYMENT",0);
        jdbc.update("UPDATE projects SET payment_opened_at=?,payment_deadline=? WHERE id=?",db(LocalDateTime.now().minusHours(1)),db(LocalDateTime.now().plusDays(1)),payment);
        long ticket=ticketWithPayment(payment,saveMember(MemberType.FAN),"JP",1,"PAYMENT_PENDING","WAITING");
        jdbc.update("UPDATE payments SET payment_deadline=? WHERE participation_id=?",db(LocalDateTime.now().plusHours(10)),ticket);
        assertThat(read("/api/v1/admin/projects/"+payment,admin).get("allowedActions").toString()).contains("REMIND_PAYMENT");
        mvc.perform(post("/api/v1/projects/{id}/payment-reminders",payment).header("Authorization",owner(payment))
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}"))
                .andExpect(status().isOk());
        var detail=read("/api/v1/admin/projects/"+payment,admin);
        assertThat(detail.get("allowedActions").toString()).doesNotContain("REMIND_PAYMENT");
        assertThat(detail.get("nextReminderAvailableAt").isTextual()).isTrue();
        jdbc.update("UPDATE projects SET failure_decision_pending_at=? WHERE id=?",db(LocalDateTime.now()),payment);
        assertThat(read("/api/v1/admin/projects/"+payment,admin).get("allowedActions").isEmpty()).isTrue();
    }

    @Test void 칩_여섯개는_겹치지_않고_전체와_합계가_같다() throws Exception {
        long project=saveProject("PRODUCTION",0);
        String keyword="chip-"+project;
        jdbc.update("UPDATE projects SET title=?,production_completed_at=? WHERE id=?",keyword,db(LocalDateTime.now()),project);
        long waiting=survey(artistOf(project),"KEYRING",List.of(),LocalDateTime.now().minusDays(1));
        jdbc.update("UPDATE surveys SET title=? WHERE id=?",keyword,waiting);
        long ended=survey(artistOf(project),"KEYRING",List.of(),LocalDateTime.now().minusDays(1));
        jdbc.update("UPDATE surveys SET title=?,status='CANCELLED' WHERE id=?",keyword,ended);
        var chips=read("/api/v1/admin/studio-items?keyword="+keyword,admin()).get("chipCounts");
        long sum=0;for(String key:List.of("SURVEY","RECRUITING","PAYMENT","PAYMENT_COMPLETE","PRODUCTION","ENDED"))sum+=chips.get(key).asLong();
        assertThat(sum).isEqualTo(chips.get("ALL").asLong()).isEqualTo(3);
        assertThat(chips.get("PRODUCTION").asLong()).isEqualTo(1);
        assertThat(chips.get("SURVEY").asLong()).isEqualTo(1);
    }

    @Test void 신고_OR필터와_처리이력에_관리자와_작가를_제공한다() throws Exception {
        long project=saveProject("PRODUCTION",0);
        long artist=artistOf(project);
        String admin=admin();
        long report=seed(ReportTargetType.PROJECT,project,artist,"report");
        seed(ReportTargetType.ARTIST,artist,artist,"artist report");
        var page=read("/api/v1/admin/reports?targetType=PROJECT,ARTIST",admin);
        assertThat(page.get("content").findValuesAsText("targetType")).contains("PROJECT","ARTIST");
        resolve(admin,"PROJECT",project,List.of(report),"WARN_ARTIST","처리 사유",revision(project),"admin-feedback-warning-"+project,200);
        var detail=read("/api/v1/admin/reports/PROJECT/"+project,admin);
        assertThat(detail.get("artistName").asText()).isNotBlank();
        assertThat(detail.get("resolutionHistory").get(0).get("action").asText()).isEqualTo("WARN_ARTIST");
        assertThat(detail.get("resolutionHistory").get(0).get("actorName").asText()).isNotBlank();
        assertThat(detail.get("artist").get("warningHistory").get(0).get("actorName").asText()).isNotBlank();
        long member=jdbc.queryForObject("SELECT member_id FROM artists WHERE id=?",Long.class,artist);
        var sanctions=read("/api/v1/admin/members/"+member,admin).get("sanctions");
        assertThat(sanctions.findValuesAsText("actorName")).anyMatch(s->!s.isBlank());
    }

    @Test void 문의_사용자와_관리자_응답키와_접근범위를_유지한다() throws Exception {
        var fan=saveMember(MemberType.FAN);String token=bearer(fan),admin=admin();
        long project=saveProject("PRODUCTION",0);paidTicket(project,fan,"JP",1,"PRODUCTION");
        var created=data(mvc.perform(post("/api/v1/support/inquiries").header("Authorization",token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("category","SHIPPING","title","배송","content","문의","projectId",project))))
                .andExpect(status().isCreated()).andReturn());
        long id=created.get("inquiryId").asLong();
        assertThat(AdminFeedbackContractIntegrationTest.keys(read("/api/v1/support/inquiries/"+id,token))).containsExactly("inquiryId","category","title","content","status","createdAt","answer","project");
        var detail=read("/api/v1/admin/support/inquiries/"+id,admin);
        assertThat(detail.get("projectTitle").asText()).isEqualTo("테스트 키링");
        assertThat(read("/api/v1/admin/support/inquiries?keyword="+fan.getNickname(),admin).get("content").get(0).get("memberId").asLong()).isEqualTo(fan.getId());
        mvc.perform(get("/api/v1/admin/support/inquiries/{id}",id).header("Authorization",token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/support/inquiries/{id}",id).header("Authorization",bearer(saveMember(MemberType.FAN)))).andExpect(status().isNotFound());
    }
}
