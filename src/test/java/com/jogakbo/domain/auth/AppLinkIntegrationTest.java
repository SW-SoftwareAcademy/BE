package com.jogakbo.domain.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:app-links;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "logging.level.org.hibernate.SQL=OFF",
        "app.app-links.ios-app-ids=ABCDE12345.com.jogakbo.app",
        "app.app-links.android-sha256-fingerprints=AA:BB:CC, DD:EE:FF",
        "app.auth.password-reset-link-base-url=https://api.example.test/auth/password/reset",
        "app.jwt.secret=test-jwt-secret-key-with-at-least-32-characters"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class AppLinkIntegrationTest {
    @Autowired MockMvc mvc;

    @Test
    void 인증_없이_iOS_유니버설_링크_파일을_JSON으로_준다() throws Exception {
        mvc.perform(get("/.well-known/apple-app-site-association"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.applinks.details[0].appIDs[0]").value("ABCDE12345.com.jogakbo.app"))
                .andExpect(jsonPath("$.applinks.details[0].components[0]['/']").value("/auth/password/reset"))
                .andExpect(jsonPath("$.applinks.details[0].paths[0]").value("/auth/password/reset"))
                .andExpect(jsonPath("$.success").doesNotExist());
    }

    @Test
    void 인증_없이_Android_앱_링크_파일을_준다() throws Exception {
        mvc.perform(get("/.well-known/assetlinks.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].relation[0]").value("delegate_permission/common.handle_all_urls"))
                .andExpect(jsonPath("$[0].target.package_name").value("com.jogakbo.app"))
                .andExpect(jsonPath("$[0].target.sha256_cert_fingerprints[0]").value("AA:BB:CC"))
                .andExpect(jsonPath("$[0].target.sha256_cert_fingerprints[1]").value("DD:EE:FF"));
    }

    @Test
    void 앱이_없을_때_안내_페이지는_토큰을_인코딩해_앱_링크로만_넘긴다() throws Exception {
        mvc.perform(get("/auth/password/reset").param("token", "a\"b<c>&d"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(content().string(containsString("jogakbo://auth/password/reset?token=a%22b%3Cc%3E%26d")))
                .andExpect(content().string(not(containsString("a\"b<c>"))));
    }
}
