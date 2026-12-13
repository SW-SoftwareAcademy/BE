package com.jogakbo.domain.artist;

import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=${ARTIST_FOLLOW_TEST_DB_URL:jdbc:h2:mem:artist_follow;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${ARTIST_FOLLOW_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${ARTIST_FOLLOW_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=${ARTIST_FOLLOW_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${ARTIST_FOLLOW_TEST_DDL_AUTO:create-drop}",
        "logging.level.org.hibernate.SQL=OFF"
})
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc
class ArtistFollowIntegrationTest {
    private static final String FOLLOW = "/api/v1/artists/{artistId}/follow";
    private static final String NOTIFICATIONS = FOLLOW + "/notifications";
    private static final String FOLLOWINGS = "/api/v1/members/me/followings";
    private static final LocalDateTime REGISTERED_AT = LocalDateTime.of(2026, 10, 10, 12, 0);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;

    @Test
    void preservesNotificationsOnRepeatedFollowAndResetsThemAfterUnfollow() throws Exception {
        Member fan = saveMember(MemberType.FAN, null);
        String token = bearer(fan);
        long artist = saveArtist("하린", ArtistStatus.APPROVED, 8);
        Long version = jdbc.queryForObject("SELECT version FROM artists WHERE id = ?", Long.class, artist);

        mvc.perform(put(FOLLOW, artist).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.artistId").value(artist))
                .andExpect(jsonPath("$.data.following").value(true))
                .andExpect(jsonPath("$.data.followerCount").value(9))
                .andExpect(jsonPath("$.data.followNotification.newProject").value(true))
                .andExpect(jsonPath("$.data.followNotification.productionUpdate").value(true));
        assertThat(jdbc.queryForObject("SELECT version FROM artists WHERE id = ?", Long.class, artist))
                .isEqualTo(version);
        jdbc.update("""
                UPDATE artist_follows SET notify_new_project = false, notify_production_update = false,
                                          created_at = ?, last_checked_at = ?
                WHERE member_id = ? AND artist_id = ?
                """, REGISTERED_AT, REGISTERED_AT, fan.getId(), artist);

        mvc.perform(put(FOLLOW, artist).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followerCount").value(9))
                .andExpect(jsonPath("$.data.followNotification.newProject").value(false))
                .andExpect(jsonPath("$.data.followNotification.productionUpdate").value(false));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM artist_follows
                WHERE member_id = ? AND artist_id = ? AND created_at = ? AND last_checked_at = ?
                """, Integer.class, fan.getId(), artist, REGISTERED_AT, REGISTERED_AT)).isEqualTo(1);

        for (int request = 0; request < 2; request++) {
            mvc.perform(delete(FOLLOW, artist).header("Authorization", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.artistId").value(artist))
                    .andExpect(jsonPath("$.data.following").value(false))
                    .andExpect(jsonPath("$.data.followerCount").value(8))
                    .andExpect(jsonPath("$.data.followNotification").doesNotHaveJsonPath());
        }
        assertThat(followCount(artist)).isZero();
        mvc.perform(get("/api/v1/artists/{id}", artist).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.following").value(false));
        assertThat(jdbc.queryForObject("SELECT version FROM artists WHERE id = ?", Long.class, artist))
                .isEqualTo(version);

        mvc.perform(put(FOLLOW, artist).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followerCount").value(9))
                .andExpect(jsonPath("$.data.followNotification.newProject").value(true))
                .andExpect(jsonPath("$.data.followNotification.productionUpdate").value(true));
        assertThat(followCount(artist)).isEqualTo(1);
        assertThat(cachedCount(artist)).isEqualTo(9);
    }

    @Test
    void concurrentRetriesApplyEachTransitionOnce() throws Exception {
        long artist = saveArtist("누리", ArtistStatus.APPROVED, 0);
        String fan = bearer(saveMember(MemberType.FAN, null));
        var requests = new ArrayList<MockHttpServletRequestBuilder>();
        for (int request = 0; request < 8; request++) {
            requests.add(put(FOLLOW, artist).header("Authorization", fan));
        }
        runConcurrently(requests);
        assertThat(followCount(artist)).isEqualTo(1);
        assertThat(cachedCount(artist)).isEqualTo(1);

        requests.clear();
        for (int request = 0; request < 8; request++) {
            requests.add(delete(FOLLOW, artist).header("Authorization", fan));
        }
        runConcurrently(requests);
        assertThat(followCount(artist)).isZero();
        assertThat(cachedCount(artist)).isZero();
    }

    @Test
    void concurrentRequestsFromDifferentFansAndMixedTransitionsKeepTheCountConsistent() throws Exception {
        long artist = saveArtist("해나", ArtistStatus.APPROVED, 0);
        String first = bearer(saveMember(MemberType.FAN, null));
        String second = bearer(saveMember(MemberType.FAN, null));
        String third = bearer(saveMember(MemberType.FAN, null));
        runConcurrently(List.of(put(FOLLOW, artist).header("Authorization", first),
                put(FOLLOW, artist).header("Authorization", second),
                put(FOLLOW, artist).header("Authorization", third)));
        assertThat(followCount(artist)).isEqualTo(3);
        assertThat(cachedCount(artist)).isEqualTo(3);

        runConcurrently(List.of(delete(FOLLOW, artist).header("Authorization", first),
                put(FOLLOW, artist).header("Authorization", first),
                delete(FOLLOW, artist).header("Authorization", second),
                delete(FOLLOW, artist).header("Authorization", second),
                put(FOLLOW, artist).header("Authorization", third)));
        assertThat(followCount(artist)).isBetween(1, 2);
        assertThat(cachedCount(artist)).isEqualTo(followCount(artist));
    }

    @Test
    void pagesOnlyTheSignedInFansPublicFollowingsWithStableOrderAndNotificationState() throws Exception {
        Member fan = saveMember(MemberType.FAN, null);
        Member otherFan = saveMember(MemberType.FAN, null);
        String token = bearer(fan);
        long older = saveArtist("하나", ArtistStatus.APPROVED, 1);
        long newer = saveArtist("두나", ArtistStatus.APPROVED, 1);
        long hidden = saveArtist("심사 대기", ArtistStatus.PENDING, 1);
        long other = saveArtist("다른 팬 작가", ArtistStatus.APPROVED, 1);
        saveFollow(fan.getId(), older, false, false);
        saveFollow(fan.getId(), newer, false, true);
        saveFollow(fan.getId(), hidden, true, true);
        saveFollow(otherFan.getId(), other, true, false);
        jdbc.update("UPDATE artists SET is_verified = true, profile_image_url = ? WHERE id = ?",
                "https://example.com/profile.png", newer);

        mvc.perform(get(FOLLOWINGS).param("size", "1").param("memberId", otherFan.getId().toString())
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].artistId").value(newer))
                .andExpect(jsonPath("$.data.content[0].name").value("두나"))
                .andExpect(jsonPath("$.data.content[0].verified").value(true))
                .andExpect(jsonPath("$.data.content[0].profileImageUrl").value("https://example.com/profile.png"))
                .andExpect(jsonPath("$.data.content[0].notificationEnabled").value(true))
                .andExpect(jsonPath("$.data.content[0].hasNewPost").value(false))
                .andExpect(jsonPath("$.data.content[0].activeProjectCount").value(0))
                .andExpect(jsonPath("$.data.pageInfo.page").value(0))
                .andExpect(jsonPath("$.data.pageInfo.size").value(1))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.pageInfo.totalPages").value(2));

        mvc.perform(get(FOLLOWINGS).param("page", "1").param("size", "1").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].artistId").value(older))
                .andExpect(jsonPath("$.data.content[0].notificationEnabled").value(false));

        mvc.perform(get(FOLLOWINGS).header("Authorization", bearer(otherFan)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].artistId").value(other))
                .andExpect(jsonPath("$.data.content[0].notificationEnabled").value(true))
                .andExpect(jsonPath("$.data.pageInfo.size").value(20))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));
    }

    @Test
    void returnsAnEmptyPageAndRejectsInvalidPagination() throws Exception {
        String token = bearer(saveMember(MemberType.FAN, null));
        mvc.perform(get(FOLLOWINGS).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(0));

        for (String page : List.of("-1", "not-a-number", "2147483647")) {
            mvc.perform(get(FOLLOWINGS).param("page", page).header("Authorization", token))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("GLOBAL400"));
        }
        mvc.perform(get(FOLLOWINGS).param("size", "101").header("Authorization", token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"));
    }

    @Test
    void requiresAnActiveUserAndRejectsUnknownOrPrivateArtists() throws Exception {
        long hidden = saveArtist("미승인", ArtistStatus.PENDING, 0);
        String fan = bearer(saveMember(MemberType.FAN, null));
        String artistAccount = bearer(saveMember(MemberType.ARTIST, ArtistStatus.APPROVED));
        long missing = Long.MAX_VALUE;
        for (var request : List.of(put(FOLLOW, hidden), delete(FOLLOW, hidden), get(FOLLOWINGS))) {
            mvc.perform(request).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("AUTH401"));

        }

        mvc.perform(get(FOLLOWINGS).header("Authorization", artistAccount)).andExpect(status().isOk());
        mvc.perform(put(FOLLOW, hidden).header("Authorization", artistAccount)).andExpect(status().isNotFound());
        mvc.perform(delete(FOLLOW, hidden).header("Authorization", artistAccount)).andExpect(status().isNotFound());
        for (var request : List.of(put(FOLLOW, hidden), delete(FOLLOW, hidden), put(FOLLOW, missing),
                delete(FOLLOW, missing))) {
            mvc.perform(request.header("Authorization", fan)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ARTIST404_01"));
        }
        mvc.perform(put(FOLLOW, 0).header("Authorization", fan))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"));
        assertThat(followCount(hidden)).isZero();
    }

    @Test
    void documentsFollowAndNotificationOperationsForSwagger() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.security[0]['Bearer Authentication']").isArray())
                .andExpect(jsonPath("$.paths['" + FOLLOW + "'].put.responses['200']").exists())
                .andExpect(jsonPath("$.paths['" + FOLLOW + "'].put.requestBody").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.paths['" + FOLLOW + "'].delete.responses['200']").exists())
                .andExpect(jsonPath("$.paths['" + FOLLOWINGS + "'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['" + NOTIFICATIONS + "'].patch.responses['409']").exists())
                .andExpect(jsonPath("$.components.schemas.ArtistFollowNotificationRequest.properties.newProject.type")
                        .value("boolean"));
    }

    @Test
    void updatesOnlySuppliedNotificationsAndReflectsThemInTheFollowingsList() throws Exception {
        long artist = saveArtist("알림 설정", ArtistStatus.APPROVED, 0);
        String fan = bearer(saveMember(MemberType.FAN, null));
        mvc.perform(put(FOLLOW, artist).header("Authorization", fan)).andExpect(status().isOk());

        mvc.perform(patch(NOTIFICATIONS, artist).header("Authorization", fan).contentType("application/json")
                        .content("{\"newProject\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.artistId").value(artist))
                .andExpect(jsonPath("$.data.newProject").value(false))
                .andExpect(jsonPath("$.data.productionUpdate").value(true));
        mvc.perform(put(FOLLOW, artist).header("Authorization", fan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followNotification.newProject").value(false))
                .andExpect(jsonPath("$.data.followNotification.productionUpdate").value(true));

        mvc.perform(patch(NOTIFICATIONS, artist).header("Authorization", fan).contentType("application/json")
                        .content("{\"productionUpdate\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newProject").value(false))
                .andExpect(jsonPath("$.data.productionUpdate").value(false));
        mvc.perform(patch(NOTIFICATIONS, artist).header("Authorization", fan).contentType("application/json")
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newProject").value(false))
                .andExpect(jsonPath("$.data.productionUpdate").value(false));
        mvc.perform(get(FOLLOWINGS).header("Authorization", fan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].notificationEnabled").value(false));
        assertThat(cachedCount(artist)).isEqualTo(1);
    }

    @Test
    void appliesConcurrentPartialUpdatesWithoutLosingEitherValue() throws Exception {
        long artist = saveArtist("동시 알림 설정", ArtistStatus.APPROVED, 0);
        String fan = bearer(saveMember(MemberType.FAN, null));
        mvc.perform(put(FOLLOW, artist).header("Authorization", fan)).andExpect(status().isOk());

        runConcurrently(List.of(
                patch(NOTIFICATIONS, artist).header("Authorization", fan).contentType("application/json")
                        .content("{\"newProject\":false}"),
                patch(NOTIFICATIONS, artist).header("Authorization", fan).contentType("application/json")
                        .content("{\"productionUpdate\":false}")));
        mvc.perform(put(FOLLOW, artist).header("Authorization", fan))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followNotification.newProject").value(false))
                .andExpect(jsonPath("$.data.followNotification.productionUpdate").value(false));
    }

    @Test
    void rejectsInvalidNotificationValuesAndChangesOnlyTheFansOwnFollow() throws Exception {
        long artist = saveArtist("설정 권한", ArtistStatus.APPROVED, 0);
        long hiddenArtist = saveArtist("알림 비공개", ArtistStatus.PENDING, 0);
        String follower = bearer(saveMember(MemberType.FAN, null));
        String otherFan = bearer(saveMember(MemberType.FAN, null));
        String artistAccount = bearer(saveMember(MemberType.ARTIST, ArtistStatus.APPROVED));
        String body = "{\"newProject\":false,\"productionUpdate\":false}";
        mvc.perform(put(FOLLOW, artist).header("Authorization", follower)).andExpect(status().isOk());

        mvc.perform(patch(NOTIFICATIONS, artist).contentType("application/json").content(body))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
        mvc.perform(patch(NOTIFICATIONS, artist).header("Authorization", artistAccount)
                        .contentType("application/json").content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ARTIST409_01"));
        mvc.perform(patch(NOTIFICATIONS, artist).header("Authorization", otherFan)
                        .contentType("application/json").content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ARTIST409_01"));
        mvc.perform(patch(NOTIFICATIONS, hiddenArtist).header("Authorization", follower)
                        .contentType("application/json").content(body))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ARTIST404_01"));
        mvc.perform(patch(NOTIFICATIONS, artist).header("Authorization", follower)
                        .contentType("application/json").content("{\"newProject\":\"false\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));

        mvc.perform(put(FOLLOW, artist).header("Authorization", follower))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followNotification.newProject").value(true))
                .andExpect(jsonPath("$.data.followNotification.productionUpdate").value(true));
    }

    private void runConcurrently(List<MockHttpServletRequestBuilder> requests) throws Exception {
        var ready = new CountDownLatch(requests.size());
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(requests.size());
        List<Future<?>> results = new ArrayList<>();
        try {
            for (var request : requests) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                    mvc.perform(request).andExpect(status().isOk());
                    return null;
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<?> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    private int followCount(long artist) {
        return jdbc.queryForObject("SELECT count(*) FROM artist_follows WHERE artist_id = ?", Integer.class, artist);
    }

    private int cachedCount(long artist) {
        return jdbc.queryForObject("SELECT follower_count FROM artists WHERE id = ?", Integer.class, artist);
    }

    private void saveFollow(long member, long artist, boolean newProject, boolean productionUpdate) {
        jdbc.update("""
                INSERT INTO artist_follows (member_id, artist_id, notify_new_project, notify_production_update, created_at)
                VALUES (?, ?, ?, ?, ?)
                """, member, artist, newProject, productionUpdate, REGISTERED_AT);
    }

    private long saveArtist(String name, ArtistStatus status, int followers) {
        Member owner = saveMember(MemberType.ARTIST, status);
        jdbc.update("""
                INSERT INTO artists (member_id, artist_name, follower_count, is_verified, created_at, updated_at)
                VALUES (?, ?, ?, false, ?, ?)
                """, owner.getId(), name, followers, REGISTERED_AT, REGISTERED_AT);
        return jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, owner.getId());
    }

    private Member saveMember(MemberType type, ArtistStatus artistStatus) {
        String name = UUID.randomUUID().toString().substring(0, 18);
        Member member = Member.createLocal(name + "@example.com", "unused-password-hash", name, "KR", "ko");
        member.configureSignup(type, null);
        ReflectionTestUtils.setField(member, "artistStatus", artistStatus);
        ReflectionTestUtils.setField(member, "status", MemberStatus.ACTIVE);
        return members.saveAndFlush(member);
    }

    private String bearer(Member member) {
        return "Bearer " + sessions.create(member).accessToken();
    }
}
