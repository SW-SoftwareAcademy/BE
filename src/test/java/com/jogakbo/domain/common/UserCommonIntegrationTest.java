package com.jogakbo.domain.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=${COMMON_TEST_DB_URL:jdbc:h2:mem:user_common;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${COMMON_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${COMMON_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=${COMMON_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${COMMON_TEST_DDL_AUTO:create-drop}",
        "app.auth.password-reset-link-base-url=https://test.example.com/reset",
        "app.jwt.secret=test-jwt-secret-key-with-at-least-32-characters",
        "logging.level.org.hibernate.SQL=OFF"
})
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc
@Transactional
class UserCommonIntegrationTest {
    private static final String COUNTRIES = "/api/v1/countries";
    private static final String FAQS = "/api/v1/support/faqs";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;
    @Autowired ObjectMapper json;

    @Test
    void anonymousCountriesHaveStableOrderKoreanNamesAndCountryUsdcInformation() throws Exception {
        mvc.perform(get(COUNTRIES).header("Accept-Language", "ja"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.countries[*].countryCode", contains("JP", "US", "PH", "KR")))
                .andExpect(jsonPath("$.data.countries[*].name", contains("일본", "미국", "필리핀", "한국")))
                .andExpect(jsonPath("$.data.countries[*].usdcAvailable", contains(true, true, true, false)))
                .andExpect(jsonPath("$.data.registrationPolicy.version").isNumber());
    }

    @Test
    void explicitCountryLanguageSupportsAllFourLanguages() throws Exception {
        for (var row : List.of(List.of("ko", "일본"), List.of("en", "Japan"),
                List.of("ja", "日本"), List.of("fil", "Hapon"))) {
            mvc.perform(get(COUNTRIES).param("lang", row.get(0)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.countries[0].name").value(row.get(1)));
        }
    }

    @Test
    void usesCurrentMemberLanguageAndExplicitLanguageWinsWithoutChangingPreferences() throws Exception {
        Member member = member("ja");
        String auth = bearer(member);
        mvc.perform(get(COUNTRIES).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.countries[0].name").value("日本"));
        mvc.perform(get(COUNTRIES).header("Authorization", auth).param("lang", "en"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.countries[0].name").value("Japan"));
        mvc.perform(patch("/api/v1/members/me/locale").header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"preferredLanguage\":\"fil\"}"))
                .andExpect(status().isOk());
        mvc.perform(get(COUNTRIES).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.countries[0].name").value("Hapon"));
        assertThat(members.findById(member.getId()).orElseThrow().getCountryCode()).isEqualTo("JP");
        assertThat(members.findById(member.getId()).orElseThrow().getPreferredLanguage()).isEqualTo("fil");
    }

    @Test
    void handlesSignupRegionLanguagesNullAndUnsupportedLegacyLanguages() throws Exception {
        for (var row : List.of(List.of("en-us", "Japan"), List.of("ja-JP", "日本"),
                List.of("fil-ph", "Hapon"), List.of("fr", "일본"))) {
            mvc.perform(get(COUNTRIES).header("Authorization", bearer(member(row.get(0)))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.countries[0].name").value(row.get(1)));
        }
        mvc.perform(get(COUNTRIES).header("Authorization", bearer(member(null))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.countries[0].name").value("일본"));
    }

    @Test
    void rejectsExplicitInvalidLanguagesOnBothRoutesEvenWhenMemberLanguageIsValid() throws Exception {
        String auth = bearer(member("ja"));
        for (String path : List.of(COUNTRIES, FAQS)) {
            for (String lang : List.of("", " ", "KO", "en-US", "tl", "fr", "null")) {
                mvc.perform(get(path).header("Authorization", auth).param("lang", lang))
                        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"))
                        .andExpect(jsonPath("$.success").value(false)).andExpect(jsonPath("$.data").value(nullValue()));
            }
        }
    }

    @Test
    void absentOrMissingTranslationReturnsAnEmptyListWithoutCreatingContent() throws Exception {
        clearFaqs();
        mvc.perform(get(FAQS)).andExpect(status().isOk()).andExpect(jsonPath("$.data.faqs").isEmpty());
        long id = faq(10);
        translation(id, "ko", "격리 테스트 질문", "격리 테스트 답변");
        mvc.perform(get(FAQS).param("lang", "ja"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.faqs").isEmpty());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM faq_translations", Long.class)).isEqualTo(1);
    }

    @Test
    void faqTranslationsShareIdsAndFollowMemberLanguageAndExplicitPriority() throws Exception {
        clearFaqs();
        long id = faq(10);
        for (String lang : List.of("ko", "en", "ja", "fil")) translation(id, lang, lang + " question", lang + " answer");
        for (String lang : List.of("ko", "en", "ja", "fil")) {
            mvc.perform(get(FAQS).param("lang", lang))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.faqs[0].faqId").value(id))
                    .andExpect(jsonPath("$.data.faqs[0].question").value(lang + " question"))
                    .andExpect(jsonPath("$.data.faqs[0].answer").value(lang + " answer"));
        }
        String auth = bearer(member("fil"));
        mvc.perform(get(FAQS).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.faqs[0].question").value("fil question"));
        mvc.perform(get(FAQS).header("Authorization", auth).param("lang", "ja"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.faqs[0].question").value("ja question"));
        mvc.perform(get(FAQS).header("Authorization", bearer(member("en-us"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.faqs[0].question").value("en question"));
    }

    @Test
    void returnsAllFaqsInDisplayOrderThenIdAndPreservesMultilineContent() throws Exception {
        clearFaqs();
        long later = faq(30);
        long first = faq(10);
        long tied = faq(10);
        String answer = "격리 데이터 첫째 줄\n둘째 줄 <plain text> '문구'";
        translation(later, "ko", "나중 질문", "나중 답변");
        translation(first, "ko", "첫 질문", answer);
        translation(tied, "ko", "같은 순서 질문", "같은 순서 답변");
        for (int i = 0; i < 4; i++) translation(faq(40 + i), "ko", "추가 질문 " + i, "추가 답변 " + i);
        mvc.perform(get(FAQS)).andExpect(status().isOk()).andExpect(jsonPath("$.data.faqs.length()").value(7))
                .andExpect(jsonPath("$.data.faqs[0].faqId").value(first))
                .andExpect(jsonPath("$.data.faqs[1].faqId").value(tied))
                .andExpect(jsonPath("$.data.faqs[2].faqId").value(later))
                .andExpect(jsonPath("$.data.faqs[0].answer").value(answer));
    }

    @Test
    void invalidAndRevokedTokensUseAnonymousDefaultsOnPublicRoutes() throws Exception {
        Member member = member("ja");
        String revoked = bearer(member);
        bearer(member); // Existing single-active-session policy revokes the first token.
        for (String auth : List.of("Bearer invalid", revoked)) {
            mvc.perform(get(COUNTRIES).header("Authorization", auth))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.countries[0].name").value("일본"));
            mvc.perform(get(FAQS).header("Authorization", auth)).andExpect(status().isOk());
        }
    }

    @Test
    void permitsOnlyExactGetPathsAndKeepsAdjacentAndWriteRoutesProtected() throws Exception {
        for (String path : List.of(COUNTRIES, FAQS)) {
            for (HttpMethod method : List.of(HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.HEAD)) {
                mvc.perform(request(method, path)).andExpect(status().isUnauthorized());
            }
        }
        for (String path : List.of(COUNTRIES + "/extra", FAQS + "/1", "/api/v1/support/inquiries",
                "/api/v1/admin/support/faqs", "/api/v1/members/me")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void countriesCanBeUsedByExistingAddressAndLocaleFormsWithoutBroadeningProjectFilters() throws Exception {
        Member fan = member("ko");
        String auth = bearer(fan);
        JsonNode list = json.readTree(mvc.perform(get(COUNTRIES)).andReturn().getResponse().getContentAsString())
                .path("data").path("countries");
        for (JsonNode country : list) {
            String code = country.path("countryCode").asText();
            mvc.perform(post("/api/v1/members/me/addresses").header("Authorization", auth)
                            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(java.util.Map.of(
                                    "name", "격리 테스트", "recipientName", "테스트", "phoneNumber", "+81 90-1234-5678",
                                    "countryCode", code, "address", "격리 테스트 주소", "isDefault", false))))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.data.countryCode").value(code));
            mvc.perform(patch("/api/v1/members/me/locale").header("Authorization", auth)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"countryCode\":\"" + code + "\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.countryCode").value(code));
            mvc.perform(get("/api/v1/projects").param("countryCode", code))
                    .andExpect(code.equals("KR") ? status().isBadRequest() : status().isOk());
        }
    }

    @Test
    void rankingCountryAndAllQueriesKeepTheMembersLocationUnchanged() throws Exception {
        Member member = member("en");
        String auth = bearer(member);
        for (String country : List.of("JP", "US", "PH", "KR", "ALL")) {
            mvc.perform(get("/api/v1/rankings/artists").header("Authorization", auth).param("countryCode", country))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.requestedCountryCode").value(country));
            mvc.perform(get("/api/v1/rankings/projects").header("Authorization", auth).param("countryCode", country))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.requestedCountryCode").value(country));
        }
        assertThat(members.findById(member.getId()).orElseThrow().getCountryCode()).isEqualTo("JP");
    }

    @Test
    void generatedOpenApiDescribesOptionalAuthLanguageResponsesAndTheDtoContract() throws Exception {
        JsonNode api = json.readTree(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        for (String path : List.of(COUNTRIES, FAQS)) {
            JsonNode operation = api.path("paths").path(path).path("get");
            assertThat(operation.path("security")).hasSize(2);
            assertThat(operation.path("security").get(0).isEmpty()).isTrue();
            assertThat(operation.path("security").get(1).has("Bearer Authentication")).isTrue();
            assertThat(operation.path("parameters")).hasSize(1);
            JsonNode lang = operation.path("parameters").get(0);
            assertThat(lang.path("name").asText()).isEqualTo("lang");
            assertThat(lang.path("required").asBoolean()).isFalse();
            assertThat(lang.path("schema").path("enum").toString()).isEqualTo("[\"ko\",\"en\",\"ja\",\"fil\"]");
            for (String code : List.of("200", "400", "500")) assertThat(operation.path("responses").has(code)).isTrue();
            assertThat(operation.path("responses").path("200").path("content").path("application/json").isMissingNode()).isFalse();
        }
        JsonNode schemas = api.path("components").path("schemas");
        assertThat(schemas.path("CommonCountry").path("properties").has("usdcAvailable")).isTrue();
        assertThat(schemas.path("SupportFaq").path("properties").has("faqId")).isTrue();
        assertThat(schemas.path("SupportFaq").path("properties").has("answer")).isTrue();
    }

    private Member member(String language) {
        String name = UUID.randomUUID().toString().substring(0, 8);
        return members.saveAndFlush(Member.createLocal(name + "@common.example.test", "unused-hash", name, "JP", language));
    }

    private String bearer(Member member) {
        return "Bearer " + sessions.create(member).accessToken();
    }

    private void clearFaqs() {
        jdbc.update("DELETE FROM faq_translations");
        jdbc.update("DELETE FROM faqs");
    }

    private long faq(int order) {
        jdbc.update("INSERT INTO faqs (display_order) VALUES (?)", order);
        return jdbc.queryForObject("SELECT MAX(id) FROM faqs", Long.class);
    }

    private void translation(long id, String language, String question, String answer) {
        jdbc.update("INSERT INTO faq_translations (faq_id, language_code, question, answer) VALUES (?, ?, ?, ?)",
                id, language, question, answer);
    }
}
