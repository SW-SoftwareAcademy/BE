package com.jogakbo.domain.project;
import com.fasterxml.jackson.databind.JsonNode;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class SupportInquiryIntegrationTest extends ReportTestSupport {
    static final String URL="/api/v1/support/inquiries",ADMIN_URL="/api/v1/admin/support/inquiries";
    JsonNode create(String token,String key,Object body,int code)throws Exception{
        var r=post(URL).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));if(key!=null)r.header("Idempotency-Key",key);
        return data(mvc.perform(r).andExpect(status().is(code)).andReturn());
    }
    @Test void roundTripPermissionsReplayAnswerAndQueue()throws Exception{
        String token=bearer(saveMember(MemberType.FAN)),admin=admin();var input=Map.of("category","SHIPPING","title"," 배송 문의 ","content"," 문의 본문 ");
        long id=create(token,"create",input,201).get("inquiryId").asLong();
        assertThat(create(token,"create",input,201).get("inquiryId").asLong()).isEqualTo(id);
        create(token,"create",Map.of("category","PAYMENT","title","변경","content","x"),409);
        mvc.perform(get(URL+"/"+id).header("Authorization",bearer(saveMember(MemberType.FAN)))).andExpect(status().isNotFound());
        mvc.perform(get(URL+"/"+id).header("Authorization",token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("배송 문의")).andExpect(jsonPath("$.data.member").doesNotExist()).andExpect(jsonPath("$.data.context").doesNotExist());
        mvc.perform(get(ADMIN_URL+"/"+id).header("Authorization",admin)).andExpect(status().isOk()).andExpect(jsonPath("$.data.replyTemplate.type").value("SHIPPING_DELAY"));
        String body=json.writeValueAsString(Map.of("content"," 배송 상황 확인 중입니다. ","expectedVersion",0));
        mvc.perform(post(ADMIN_URL+"/"+id+"/answer").header("Authorization",admin).header("Idempotency-Key","answer").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.delivery.inApp").value("STORED"));
        mvc.perform(post(ADMIN_URL+"/"+id+"/answer").header("Authorization",admin).header("Idempotency-Key","answer").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        mvc.perform(post(ADMIN_URL+"/"+id+"/answer").header("Authorization",admin).header("Idempotency-Key","other").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
        mvc.perform(get(URL+"/"+id).header("Authorization",token)).andExpect(jsonPath("$.data.answer.answeredBy").value("JOGAKBO 고객센터"));
        mvc.perform(get(URL+"/me?status=ANSWERED").header("Authorization",token)).andExpect(jsonPath("$.data.counts.ANSWERED").value(1));
        assertThat(jdbc.queryForObject("select count(*) from operation_emails where purpose='SUPPORT_ANSWER' and source_id=?",Long.class,id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from notifications where target_type='SUPPORT_INQUIRY' and target_id=?",Long.class,id)).isEqualTo(1);
        create(admin,null,input,403);mvc.perform(get(URL+"/me")).andExpect(status().isUnauthorized());
    }
    @Test void projectAssociationAndSettlementCategoryAreProtected()throws Exception{
        var fan=saveMember(MemberType.FAN);String token=bearer(fan);long p=saveProject("TAKEN_DOWN",0);destination(p,"JP",1);
        create(token,null,Map.of("category","SHIPPING","title","x","content","y","projectId",p),404);
        create(token,null,Map.of("category","SETTLEMENT","title","x","content","y"),400);
        paidTicket(p,fan,"US",1,"PRODUCTION");long id=create(token,null,Map.of("category","SHIPPING","title","x","content","y","projectId",p),201).get("inquiryId").asLong();
        mvc.perform(get(ADMIN_URL+"/"+id).header("Authorization",admin())).andExpect(status().isOk()).andExpect(jsonPath("$.data.context.countryCode").value("US"))
                .andExpect(jsonPath("$.data.context.projectStatus").value("TAKEN_DOWN"));
        create(owner(p),null,Map.of("category","SETTLEMENT","title","정산","content","y","projectId",p),201);
    }
    @Test void waitingLimitIsSerializedUnderConcurrentCreates()throws Exception{
        String token=bearer(saveMember(MemberType.FAN));for(int i=0;i<4;i++)create(token,null,Map.of("category","PAYMENT","title","x","content","y"),201);
        var executor=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try{var futures=new ArrayList<Future<Integer>>();for(int i=0;i<2;i++)futures.add(executor.submit(()->{start.await();return mvc.perform(post(URL).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"PAYMENT\",\"title\":\"x\",\"content\":\"y\"}")).andReturn().getResponse().getStatus();}));
            start.countDown();var codes=new ArrayList<Integer>();for(var f:futures)codes.add(f.get(20,TimeUnit.SECONDS));assertThat(codes).containsExactlyInAnyOrder(201,409);
        }finally{executor.shutdownNow();}
        mvc.perform(get(URL+"/me").header("Authorization",token)).andExpect(jsonPath("$.data.counts.WAITING").value(5));
    }
    @Test void invalidStatesAndLiteralSearchDoNotLeak()throws Exception{
        String admin=admin();mvc.perform(get(ADMIN_URL+"?keyword=%_&status=WAITING").header("Authorization",admin)).andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
        mvc.perform(get(ADMIN_URL+"?status=ALL").header("Authorization",admin)).andExpect(status().isBadRequest());
        mvc.perform(get(URL+"/me?status=INVALID").header("Authorization",bearer(saveMember(MemberType.FAN)))).andExpect(status().isBadRequest());
        create(bearer(saveMember(MemberType.FAN)),null,Map.of("category","OTHER","title","x","content","y"),400);
    }
}
