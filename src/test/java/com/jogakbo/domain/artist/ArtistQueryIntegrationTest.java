package com.jogakbo.domain.artist;

import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:artist;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc
class ArtistQueryIntegrationTest {
    private static final String ARTISTS = "/api/v1/artists";
    private static final LocalDateTime REGISTERED_AT = LocalDateTime.of(2026, 10, 10, 12, 0);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;

    @BeforeEach
    void clearArtistCatalog() {
        jdbc.update("DELETE FROM artist_follows");
        jdbc.update("DELETE FROM artists");
    }

    @Test
    void searchesAndFiltersThePublicCatalogWithStablePagination() throws Exception {
        long first = saveArtist("한별", "Han_Byeol", "ILLUSTRATION,WEBTOON", 10, ArtistStatus.APPROVED, MemberStatus.ACTIVE);
        long second = saveArtist("은별", "Eun-Byeol", "CHARACTER", 35, ArtistStatus.APPROVED, MemberStatus.ACTIVE);
        saveArtist("샛별", "Saet-Byeol", "ILLUSTRATION", 99, ArtistStatus.PENDING, MemberStatus.ACTIVE);
        saveArtist("봄별", "Bom-Byeol", "ILLUSTRATION", 99, ArtistStatus.APPROVED, MemberStatus.SUSPENDED);
        saveArtist("별상점", "Byeol", "WEBTOON", 5, ArtistStatus.APPROVED, MemberStatus.ACTIVE);

        mvc.perform(get(ARTISTS).param("keyword", "  별  ").param("genres", "ILLUSTRATION, CHARACTER")
                        .param("sort", "FOLLOWERS").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].artistId").value(second))
                .andExpect(jsonPath("$.data.content[0].following").value(false))
                .andExpect(jsonPath("$.data.content[0].previewImageUrls").isEmpty())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.pageInfo.totalPages").value(2));

        mvc.perform(get(ARTISTS).param("keyword", "HAN_"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].artistId").value(first))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));

        mvc.perform(get(ARTISTS).param("keyword", "%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(0));
    }

    @Test
    void onlyShowsTheAuthenticatedFansOwnFollowSettings() throws Exception {
        long artistId = saveArtist("하린", "ha-rin", null, 1, ArtistStatus.APPROVED, MemberStatus.ACTIVE);
        Member follower = saveMember(MemberType.FAN, null, MemberStatus.ACTIVE);
        Member anotherFan = saveMember(MemberType.FAN, null, MemberStatus.ACTIVE);
        jdbc.update("""
                INSERT INTO artist_follows (member_id, artist_id, notify_new_project, notify_production_update, created_at)
                VALUES (?, ?, true, false, ?)
                """, follower.getId(), artistId, REGISTERED_AT);
        jdbc.update("""
                UPDATE artists SET worldview = ?, characters = ? FORMAT JSON, channels = ? FORMAT JSON WHERE id = ?
                """, "달과 숲 이야기", """
                [{"name":"달토끼","description":"설화 속 토끼"}]
                """, """
                {"discord":{"name":"작업실","url":"https://discord.gg/example","memberCount":42}}
                """, artistId);

        mvc.perform(get(ARTISTS + "/{artistId}", artistId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.following").value(false))
                .andExpect(jsonPath("$.data.followNotification").isEmpty())
                .andExpect(jsonPath("$.data.worldview").value("달과 숲 이야기"))
                .andExpect(jsonPath("$.data.characters[0].name").value("달토끼"))
                .andExpect(jsonPath("$.data.channels.discord.memberCount").value(42))
                .andExpect(jsonPath("$.data.channels.kakaoOpenChat").isEmpty())
                .andExpect(jsonPath("$.data.memberId").doesNotExist());

        mvc.perform(get(ARTISTS + "/{artistId}", artistId).header("Authorization", bearer(follower)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.following").value(true))
                .andExpect(jsonPath("$.data.followNotification.newProject").value(true))
                .andExpect(jsonPath("$.data.followNotification.productionUpdate").value(false));

        mvc.perform(get(ARTISTS + "/{artistId}", artistId).header("Authorization", bearer(anotherFan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.following").value(false));

        mvc.perform(get(ARTISTS).header("Authorization", bearer(follower)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].following").value(true));
    }

    @Test
    void hidesUnapprovedArtistsAndRejectsInvalidIds() throws Exception {
        long id = saveArtist("심사 중", null, null, 0, ArtistStatus.PENDING, MemberStatus.ACTIVE);

        mvc.perform(get(ARTISTS + "/{artistId}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ARTIST404_01"));
        mvc.perform(get(ARTISTS + "/{artistId}", 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"));
    }

    @ParameterizedTest
    @CsvSource({"sort, invalid", "genres, 'WEBTOON,K-POP'", "size, 101", "page, -1", "goodsTypes, UNKNOWN"})
    void rejectsInvalidSearchOptions(String name, String value) throws Exception {
        mvc.perform(get(ARTISTS).param(name, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"));
    }

    @Test
    void reportsKnownConditionsThatDependOnFutureData() throws Exception {
        mvc.perform(get(ARTISTS).param("goodsTypes", "KEYRING"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ARTIST503_01"));
    }

    @Test
    void documentsBothReadsWithOptionalBearerAuthentication() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/artists'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/artists'].get.security[1]['Bearer Authentication']").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/artists/{artistId}'].get.security[1]['Bearer Authentication']").isArray());
    }

    @Test
    void documentsEditableProfileFieldsForSwagger() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/artists/me'].patch.requestBody.content['application/json'].schema['$ref']")
                        .value("#/components/schemas/ArtistProfileUpdateRequest"))
                .andExpect(jsonPath("$.components.schemas.ArtistProfileUpdateRequest.properties.expectedVersion.description").isNotEmpty())
                .andExpect(jsonPath("$.components.schemas.ArtistProfileUpdateRequest.properties.profileImageFileId.description").isNotEmpty());
    }

    private long saveArtist(String name, String romanizedName, String genres, int followers,
                            ArtistStatus artistStatus, MemberStatus status) {
        Member owner = saveMember(MemberType.ARTIST, artistStatus, status);
        jdbc.update("""
                INSERT INTO artists (member_id, artist_name, romanized_name, genres, follower_count,
                                     is_verified, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, false, ?, ?)
                """, owner.getId(), name, romanizedName, genres, followers, REGISTERED_AT, REGISTERED_AT);
        return jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, owner.getId());
    }

    private Member saveMember(MemberType type, ArtistStatus artistStatus, MemberStatus status) {
        String name = UUID.randomUUID().toString().substring(0, 18);
        Member member = Member.createLocal(name + "@example.com", "unused-password-hash", name, "KR", "ko");
        member.configureSignup(type, null);
        ReflectionTestUtils.setField(member, "artistStatus", artistStatus);
        ReflectionTestUtils.setField(member, "status", status);
        return members.saveAndFlush(member);
    }

    private String bearer(Member member) {
        return "Bearer " + sessions.create(member).accessToken();
    }
}
