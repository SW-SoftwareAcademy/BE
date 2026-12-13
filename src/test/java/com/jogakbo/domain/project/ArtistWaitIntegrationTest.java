package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ArtistWaitIntegrationTest extends ProjectFeatureTestSupport {
    private static final String URL="/api/v1/artist-waits";
    @Test void namesThatComposeOnlyAfterLowercasingShareTheSameWait() throws Exception {
        String suffix=UUID.randomUUID().toString(),token=bearer(saveMember(MemberType.FAN));
        mvc.perform(put(URL).param("name","J\u030c"+suffix).header("Authorization",token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(1));
        mvc.perform(put(URL).param("name","\u01f0"+suffix).header("Authorization",token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(1));
        mvc.perform(delete(URL).param("name","\u01f0"+suffix).header("Authorization",token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(0));
    }
    @Test void persistsRealCountsWithUnicodeNormalizationAndOwnerOnlyCancellation() throws Exception {
        String name="Ｍｉｎｔ　Ｆｏｘ "+UUID.randomUUID(), normalized=java.text.Normalizer.normalize(name,java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        String first=bearer(saveMember(MemberType.FAN)), second=bearer(saveMember(MemberType.FAN));
        mvc.perform(get(URL).param("name",name)).andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(0));
        mvc.perform(put(URL).param("name",name)).andExpect(status().isUnauthorized());
        mvc.perform(put(URL).param("name",name).header("Authorization",first)).andExpect(status().isOk()).andExpect(jsonPath("$.data.count").value(1));
        mvc.perform(put(URL).param("name",normalized).header("Authorization",first)).andExpect(jsonPath("$.data.count").value(1));
        mvc.perform(put(URL).param("name",normalized).header("Authorization",second)).andExpect(jsonPath("$.data.count").value(2));
        mvc.perform(delete(URL).param("name",name).header("Authorization",first)).andExpect(jsonPath("$.data.count").value(1));
        mvc.perform(delete(URL).param("name",name).header("Authorization",first)).andExpect(jsonPath("$.data.count").value(1));
        mvc.perform(get(URL).param("name",normalized).header("Authorization",second)).andExpect(jsonPath("$.data.waiting").value(true));
        mvc.perform(get(URL).param("name"," ")).andExpect(status().isBadRequest());
    }
    @Test void concurrentDuplicateRequestsOnlyCreateOneRowAndInactiveMembersDoNotCount() throws Exception {
        String name=UUID.randomUUID().toString();var fan=saveMember(MemberType.FAN);String token=bearer(fan);
        try(var pool=Executors.newFixedThreadPool(2)){
            var gate=new CountDownLatch(1);
            Callable<Integer> call=()->{gate.await();return mvc.perform(put(URL).param("name",name).header("Authorization",token)).andReturn().getResponse().getStatus();};
            var a=pool.submit(call);var b=pool.submit(call);gate.countDown();
            assertThat(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS))).containsExactly(200,200);
        }
        assertThat(jdbc.queryForObject("select count(*) from artist_wait_requests where member_id=?",Long.class,fan.getId())).isEqualTo(1);
        jdbc.update("update members set status='SUSPENDED' where id=?",fan.getId());
        mvc.perform(get(URL).param("name",name)).andExpect(jsonPath("$.data.count").value(0));
    }
}
