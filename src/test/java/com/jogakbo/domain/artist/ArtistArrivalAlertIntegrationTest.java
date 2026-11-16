package com.jogakbo.domain.artist;

import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=${ARTIST_ARRIVAL_TEST_DB_URL:jdbc:h2:mem:artist_arrival;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${ARTIST_ARRIVAL_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${ARTIST_ARRIVAL_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=${ARTIST_ARRIVAL_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${ARTIST_ARRIVAL_TEST_DDL_AUTO:create-drop}",
        "logging.level.org.hibernate.SQL=OFF"
})
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc
class ArtistArrivalAlertIntegrationTest {
    private static final String ALERTS = "/api/v1/artists/arrival-alerts";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;

    @BeforeEach
    void clearAlerts() {
        jdbc.update("DELETE FROM artist_arrival_alerts");
    }

    @Test
    void matchesTrimmedCaseInsensitiveKeywordsAndReportsOnlyTheViewersRequest() throws Exception {
        String first = bearer(MemberType.FAN);
        String second = bearer(MemberType.FAN);
        mvc.perform(get(ALERTS).param("keyword", "   CAFE 작가  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.keyword").value("cafe 작가"))
                .andExpect(jsonPath("$.data.waitingCount").value(0))
                .andExpect(jsonPath("$.data.requested").value(false));

        for (String keyword : List.of("  CAFE 작가  ", "cafe 작가")) {
            mvc.perform(post(ALERTS).header("Authorization", first).contentType("application/json")
                            .content("{\"keyword\":\"" + keyword + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.waitingCount").value(1))
                    .andExpect(jsonPath("$.data.requested").value(true));
        }

        mvc.perform(get(ALERTS).param("keyword", "café 작가"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.waitingCount").value(0));

        mvc.perform(get(ALERTS).param("keyword", "Cafe 작가").header("Authorization", first))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.waitingCount").value(1))
                .andExpect(jsonPath("$.data.requested").value(true));

        mvc.perform(get(ALERTS).param("keyword", "Cafe 작가").header("Authorization", second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.waitingCount").value(1))
                .andExpect(jsonPath("$.data.requested").value(false));

        mvc.perform(get(ALERTS).param("keyword", "CAFE 작가"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.waitingCount").value(1))
                .andExpect(jsonPath("$.data.requested").value(false));
    }

    @Test
    void excludesNotifiedRequestsFromTheWaitingCountWithoutRegisteringThemAgain() throws Exception {
        String fan = bearer(MemberType.FAN);
        String body = "{\"keyword\":\"달토끼\"}";
        mvc.perform(post(ALERTS).header("Authorization", fan).contentType("application/json").content(body))
                .andExpect(status().isOk());
        jdbc.update("UPDATE artist_arrival_alerts SET notified_at = CURRENT_TIMESTAMP WHERE keyword = ?", "달토끼");

        mvc.perform(post(ALERTS).header("Authorization", fan).contentType("application/json").content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requested").value(true))
                .andExpect(jsonPath("$.data.waitingCount").value(0));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM artist_arrival_alerts", Integer.class)).isEqualTo(1);
    }

    @Test
    void countsConcurrentRetriesFromEachFanOnce() throws Exception {
        String first = bearer(MemberType.FAN);
        String second = bearer(MemberType.FAN);
        var start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(8)) {
            for (String token : List.of(first, second, first, second, first, second, first, second)) {
                results.add(executor.submit(() -> {
                    assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                    mvc.perform(post(ALERTS).header("Authorization", token).contentType("application/json")
                                    .content("{\"keyword\":\"  Moon  \"}"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.data.requested").value(true));
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        }
        mvc.perform(get(ALERTS).param("keyword", "moon"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.waitingCount").value(2));
    }

    @Test
    void rejectsInvalidKeywordsAndRequiresAFanForRequests() throws Exception {
        String body = "{\"keyword\":\"달토끼\"}";
        mvc.perform(post(ALERTS).contentType("application/json").content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH401"));
        mvc.perform(post(ALERTS).header("Authorization", bearer(MemberType.ARTIST))
                        .contentType("application/json").content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTH403"));

        mvc.perform(get(ALERTS)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get(ALERTS).param("keyword", "  "))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        String fan = bearer(MemberType.FAN);
        for (String invalid : List.of("{}", "{\"keyword\":7}", "{\"keyword\":\"   \"}",
                "{\"keyword\":\"" + "x".repeat(31) + "\"}")) {
            mvc.perform(post(ALERTS).header("Authorization", fan).contentType("application/json").content(invalid))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("GLOBAL400"));
        }
        mvc.perform(post(ALERTS).header("Authorization", fan).contentType("application/json").content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400_01"));
    }

    @Test
    void marksOnlyTheStatusRouteAsOptionalAuthenticationInSwagger() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + ALERTS + "'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['" + ALERTS + "'].get.security[1]['Bearer Authentication']").isArray())
                .andExpect(jsonPath("$.paths['" + ALERTS + "'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['" + ALERTS + "'].post.security").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.components.schemas.ArtistArrivalAlertRequest.properties.keyword.type").value("string"));
    }

    private String bearer(MemberType type) {
        String name = UUID.randomUUID().toString().substring(0, 18);
        Member member = Member.createLocal(name + "@example.com", "unused-password-hash", name, "KR", "ko");
        member.configureSignup(type, null);
        return "Bearer " + sessions.create(members.saveAndFlush(member)).accessToken();
    }
}
