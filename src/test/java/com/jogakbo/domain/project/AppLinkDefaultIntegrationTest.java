package com.jogakbo.domain.project;

import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 별도 환경변수 없이 제공되는 Android 디버그 앱 링크 계약 */
class AppLinkDefaultIntegrationTest extends AppFeedbackTestSupport {
    @Test
    void 기본_Android_앱_서명을_공개하고_미설정_iOS는_404로_둔다() throws Exception {
        mvc.perform(get("/.well-known/apple-app-site-association")).andExpect(status().isNotFound());
        mvc.perform(get("/.well-known/assetlinks.json")).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$[0].target.package_name")
                        .value("com.jogakbo.app"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$[0].target.sha256_cert_fingerprints[0]")
                        .value("FA:C6:17:45:DC:09:03:78:6F:B9:ED:E6:2A:96:2B:39:9F:73:48:F0:BB:6F:89:9B:83:32:66:75:91:03:3B:9C"));
        mvc.perform(get("/auth/password/reset").param("token", "abc")).andExpect(status().isOk());
    }
}
