package com.jogakbo.domain.project;

import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 앱 링크 설정이 없을 때의 동작 */
class AppLinkDefaultIntegrationTest extends AppFeedbackTestSupport {
    @Test
    void 앱_링크_설정이_없으면_설정_파일은_404이고_안내_페이지는_열린다() throws Exception {
        mvc.perform(get("/.well-known/apple-app-site-association")).andExpect(status().isNotFound());
        mvc.perform(get("/.well-known/assetlinks.json")).andExpect(status().isNotFound());
        mvc.perform(get("/auth/password/reset").param("token", "abc")).andExpect(status().isOk());
    }
}
