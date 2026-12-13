package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReviewWriteIntegrationTest extends ProjectLifecycleTestSupport {
    @org.junit.jupiter.api.io.TempDir static java.nio.file.Path uploads;
    @org.springframework.test.context.DynamicPropertySource
    static void storage(org.springframework.test.context.DynamicPropertyRegistry registry){registry.add("app.files.storage-directory",()->uploads.toString());}
    String body(){return "{\"ratings\":{\"goods\":\"만족해요\",\"schedule\":\"잘 지켰어요\",\"communication\":\"친절했어요\"},\"content\":\"오래 기다렸지만 굿즈가 마음에 들어요.\",\"imageUrls\":[]}";}
    @Test void savesAndReloadsReviewWithDuplicateAndOwnershipProtection() throws Exception {
        long project=saveProject("SHIPPED",0);destination(project,"JP",1);var fan=saveMember(MemberType.FAN);
        long ticket=paidTicket(project,fan,"JP",1,"RECEIVED");String url="/api/v1/participations/"+ticket+"/review",token=bearer(fan);
        mvc.perform(get(url).header("Authorization",token)).andExpect(jsonPath("$.data.canWrite").value(true));
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(1,1,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",bytes);
        var upload=mvc.perform(multipart("/api/v1/files").file(new org.springframework.mock.web.MockMultipartFile("file","photo.png","image/png",bytes.toByteArray()))
                .param("purpose","REVIEW_IMAGE").header("Authorization",token)).andExpect(status().isCreated()).andReturn();
        String photo=json.readTree(upload.getResponse().getContentAsString()).at("/data/url").asText();
        String submission=body().replace("[]",json.writeValueAsString(List.of(photo)));
        for(int i=0;i<2;i++)mvc.perform(post(url).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(submission)).andExpect(status().isCreated()).andExpect(jsonPath("$.data.written").value(true));
        mvc.perform(get(url).header("Authorization",token)).andExpect(jsonPath("$.data.canWrite").value(false)).andExpect(jsonPath("$.data.content").value("오래 기다렸지만 굿즈가 마음에 들어요."));
        mvc.perform(get(url).header("Authorization",token)).andExpect(jsonPath("$.data.imageUrls[0]").value(photo));
        assertThat(jdbc.queryForObject("select count(*) from reviews where participation_id=?",Long.class,ticket)).isEqualTo(1);
        mvc.perform(post(url).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(body().replace("오래 기다렸지만","정말 예쁘고"))).andExpect(status().isConflict());
        mvc.perform(get(url).header("Authorization",bearer(saveMember(MemberType.FAN)))).andExpect(status().isNotFound());
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body())).andExpect(status().isUnauthorized());
    }
    @Test void blocksUnreceivedRefundedAndForeignPhotosAndSerializesConcurrentWrites() throws Exception {
        long project=saveProject("SHIPPED",0);destination(project,"JP",1);var fan=saveMember(MemberType.FAN);
        long ticket=paidTicket(project,fan,"JP",1,"SHIPPED");String url="/api/v1/participations/"+ticket+"/review",token=bearer(fan);
        mvc.perform(post(url).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(body())).andExpect(status().isConflict());
        jdbc.update("update participations set status='RECEIVED' where id=?",ticket);
        jdbc.update("update payments set status='REFUNDED' where participation_id=?",ticket);
        mvc.perform(post(url).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(body())).andExpect(status().isConflict());
        jdbc.update("update payments set status='PAID' where participation_id=?",ticket);
        mvc.perform(post(url).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(body().replace("[]","[\"https://example.test/foreign.jpg\"]"))).andExpect(status().isBadRequest());
        try(var pool=Executors.newFixedThreadPool(2)){
            var gate=new CountDownLatch(1);
            Callable<Integer> call=()->{gate.await();return mvc.perform(post(url).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(body())).andReturn().getResponse().getStatus();};
            var a=pool.submit(call);var b=pool.submit(call);gate.countDown();
            assertThat(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS))).containsExactly(201,201);
        }
        assertThat(jdbc.queryForObject("select count(*) from reviews where participation_id=?",Long.class,ticket)).isEqualTo(1);
    }
}
