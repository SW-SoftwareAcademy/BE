package com.jogakbo.domain.member;

import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.AgeGroup;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberRole;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:member_profile;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.auth.password-reset-link-base-url=https://test.example.com/reset",
        "app.jwt.secret=test-jwt-secret-key-with-at-least-32-characters"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class MemberProfileIntegrationTest {
    private static final String MY_PROFILE = "/api/v1/members/me";

    @Autowired MockMvc mvc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;

    @Test
    void readsTheProfileOfTheAuthenticatedFan() throws Exception {
        Member fan = saveMember("profile@example.com", "profile", MemberType.FAN, MemberRole.USER);
        Member other = saveMember("other@example.com", "other", MemberType.FAN, MemberRole.USER);

        mvc.perform(get(MY_PROFILE).header("Authorization", bearer(fan)).param("memberId", other.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberId").value(fan.getId()))
                .andExpect(jsonPath("$.data.email").value("profile@example.com"))
                .andExpect(jsonPath("$.data.memberType").value("FAN"))
                .andExpect(jsonPath("$.data.nickname").value("profile"))
                .andExpect(jsonPath("$.data.ageGroup").value("TWENTIES"))
                .andExpect(jsonPath("$.data.countryCode").value("JP"))
                .andExpect(jsonPath("$.data.preferredLanguage").value("ko"))
                .andExpect(jsonPath("$.data.joinedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.password").doesNotExist());
    }

    @Test
    void requiresAFanSession() throws Exception {
        Member artist = saveMember("artist@example.com", "artist", MemberType.ARTIST, MemberRole.USER);
        Member admin = saveMember("admin@example.com", "admin", MemberType.FAN, MemberRole.ADMIN);

        mvc.perform(get(MY_PROFILE)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        mvc.perform(get(MY_PROFILE).header("Authorization", bearer(artist)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH403"));
        mvc.perform(get(MY_PROFILE).header("Authorization", bearer(admin)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH403"));
    }

    @Test
    void updatesFanNicknameAndAgeGroupAndUsesTheSameNameCheckAsSignup() throws Exception {
        Member fan = saveMember("edit@example.com", "before", MemberType.FAN, MemberRole.USER);
        String authorization = bearer(fan);

        mvc.perform(patch(MY_PROFILE).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nickname":"  NewName  ","ageGroup":"THIRTIES"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("NewName"))
                .andExpect(jsonPath("$.data.ageGroup").value("THIRTIES"));
        mvc.perform(patch(MY_PROFILE).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nickname":"newname"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ageGroup").value("THIRTIES"));
        mvc.perform(get("/api/v1/auth/check-name").param("memberType", "FAN").param("name", "NEWNAME"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.available").value(false));
        mvc.perform(get(MY_PROFILE).header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("newname"))
                .andExpect(jsonPath("$.data.ageGroup").value("THIRTIES"));
    }

    @Test
    void rejectsDuplicateNamesAndChangesToEmail() throws Exception {
        Member fan = saveMember("keep@example.com", "keep", MemberType.FAN, MemberRole.USER);
        saveMember("taken@example.com", "taken", MemberType.FAN, MemberRole.USER);
        String authorization = bearer(fan);

        mvc.perform(patch(MY_PROFILE).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nickname":"TAKEN","ageGroup":"THIRTIES"}
                                """))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MEMBER409_01"));
        mvc.perform(patch(MY_PROFILE).header("Authorization", authorization).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"blocked@example.com","nickname":"somebody"}
                                """))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"))
                .andExpect(jsonPath("$.message").value("email: 수정할 수 없는 항목입니다."));
        mvc.perform(get(MY_PROFILE).header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("keep@example.com"))
                .andExpect(jsonPath("$.data.nickname").value("keep"))
                .andExpect(jsonPath("$.data.ageGroup").value("TWENTIES"));
    }

    @Test
    void changesLanguageAndDisplayCurrencyAndReadsThemBack() throws Exception {
        Member fan = saveMember("locale@example.com", "localefan", MemberType.FAN, MemberRole.USER);
        String authorization = bearer(fan);

        mvc.perform(get(MY_PROFILE).header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayCurrency").value("KRW"));
        mvc.perform(patch(MY_PROFILE + "/locale").header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"preferredLanguage":"ja"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countryCode").value("JP"))
                .andExpect(jsonPath("$.data.displayCurrency").value("KRW"));
        mvc.perform(patch(MY_PROFILE + "/locale").header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"countryCode":"JP","displayCurrency":"JPY"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.preferredLanguage").value("ja"))
                .andExpect(jsonPath("$.data.displayCurrency").value("JPY"));
        mvc.perform(get(MY_PROFILE).header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.preferredLanguage").value("ja"))
                .andExpect(jsonPath("$.data.displayCurrency").value("JPY"));
    }

    @Test
    void rejectsAnUnsupportedLanguageAndDoesNotSaveAPartialCountryChange() throws Exception {
        Member fan = saveMember("locale-guard@example.com", "guardfan", MemberType.FAN, MemberRole.USER);
        String authorization = bearer(fan);

        mvc.perform(patch(MY_PROFILE + "/locale").header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"preferredLanguage":"xx"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(patch(MY_PROFILE + "/locale").header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"countryCode":"ZZ","displayCurrency":"USD"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get(MY_PROFILE).header("Authorization", authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countryCode").value("JP"))
                .andExpect(jsonPath("$.data.displayCurrency").value("KRW"));
    }

    private Member saveMember(String email, String nickname, MemberType type, MemberRole role) {
        Member member = Member.createLocal(email, "unused-password-hash", nickname, "JP", "ko");
        member.configureSignup(type, type == MemberType.FAN ? AgeGroup.TWENTIES : null);
        ReflectionTestUtils.setField(member, "role", role);
        return members.saveAndFlush(member);
    }

    @ParameterizedTest
    @ValueSource(strings = {"KRW", "USD", "JPY", "PHP"})
    void savesEachDisplayCurrencyWithoutChangingCountryLanguageOrAnotherMember(String currency) throws Exception {
        Member fan = saveMember("currency-" + currency + "@example.com", "cur" + currency, MemberType.FAN, MemberRole.USER);
        Member other = saveMember("currency-other-" + currency + "@example.com", "other" + currency, MemberType.FAN, MemberRole.USER);
        String authorization = bearer(fan);
        mvc.perform(patch(MY_PROFILE + "/locale").header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"displayCurrency\":\"" + currency + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayCurrency").value(currency))
                .andExpect(jsonPath("$.data.countryCode").value("JP"))
                .andExpect(jsonPath("$.data.preferredLanguage").value("ko"));
        mvc.perform(get(MY_PROFILE).header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayCurrency").value(currency));
        assertThat(members.findById(other.getId()).orElseThrow().getDisplayCurrency()).isEqualTo("KRW");
    }

    private String bearer(Member member) {
        return "Bearer " + sessions.create(member).accessToken();
    }

    @Test
    void rejectsUnsupportedCurrencyWithoutSavingAnyCountryChangeAndRequiresAuthentication() throws Exception {
        Member fan = saveMember("currency-guard@example.com", "fxguard", MemberType.FAN, MemberRole.USER);
        mvc.perform(patch(MY_PROFILE + "/locale").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayCurrency\":\"PHP\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch(MY_PROFILE + "/locale").header("Authorization", bearer(fan))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"countryCode\":\"US\",\"displayCurrency\":\"EUR\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(MY_PROFILE).header("Authorization", bearer(fan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countryCode").value("JP"))
                .andExpect(jsonPath("$.data.displayCurrency").value("KRW"));
    }
}
