package com.jogakbo.domain.project;

import com.jogakbo.domain.artist.repository.ArtistRepository;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.survey.entity.Survey;
import com.jogakbo.domain.survey.repository.SurveyRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ArtistPostReadIntegrationTest extends ProjectLifecycleTestSupport {
    private static final String POSTS = "/api/v1/posts";
    @Autowired ArtistPostRepository posts;
    @Autowired ArtistRepository artists;
    @Autowired SurveyRepository surveys;

    @Test
    void listsTheArtistsPostsByRecencyAndReadsDetailWithOptionalFanIdentity() throws Exception {
        Member artist = saveMember(MemberType.ARTIST);
        long artistId = saveArtist(artist);
        long first = posts.save(new ArtistPost(artistId, "첫 작품", null, List.of())).getId();
        long latest = posts.save(new ArtistPost(artistId, "단청 작품\n두 번째 줄", null,
                List.of("https://example.test/first.png", "https://example.test/second.png"))).getId();
        Member fan = saveMember(MemberType.FAN);
        jdbc.update("INSERT INTO likes (member_id, target_type, target_id, created_at) VALUES (?, 'POST', ?, ?)",
                fan.getId(), latest, CREATED_AT);
        jdbc.update("UPDATE posts SET like_count = 1 WHERE id = ?", latest);
        jdbc.update("UPDATE posts SET image_urls = NULL WHERE id = ?", first);
        mvc.perform(get("/api/v1/artists/{id}/posts", artistId).param("size", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].postId").value(latest))
                .andExpect(jsonPath("$.data.content[0].imageUrls[0]").value("https://example.test/first.png"))
                .andExpect(jsonPath("$.data.content[0].liked").value(false))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2));
        mvc.perform(get("/api/v1/artists/{id}/posts", artistId).param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].postId").value(first))
                .andExpect(jsonPath("$.data.content[0].imageUrls").isEmpty());
        mvc.perform(get(POSTS + "/{id}", latest).header("Authorization", bearer(fan))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.artist.name").value(artist.getNickname()))
                .andExpect(jsonPath("$.data.content").value("단청 작품\n두 번째 줄"))
                .andExpect(jsonPath("$.data.likeCount").value(1)).andExpect(jsonPath("$.data.liked").value(true))
                .andExpect(jsonPath("$.data.commentCount").value(0));
        jdbc.update("UPDATE members SET status = 'WITHDRAWN' WHERE id = ?", artist.getId());
        mvc.perform(get("/api/v1/artists/{id}/posts", artistId)).andExpect(status().isNotFound());
        mvc.perform(get(POSTS + "/{id}", latest)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST404_01"));
    }

    @Test
    void returnsOwnedLinksAndHidesUnavailableOrMismatchedProjects() throws Exception {
        long project = saveProject("RECRUITING", 0);
        long artist = jdbc.queryForObject("SELECT artist_id FROM projects WHERE id = ?", Long.class, project);
        long post = posts.save(new ArtistPost(artist, "프로젝트", project, List.of())).getId();
        long survey = survey(artist, LocalDateTime.now().minusDays(2));
        long surveyPost = posts.save(new ArtistPost(artist, "조사", null, List.of())).getId();
        jdbc.update("UPDATE posts SET link_type = 'SURVEY', linked_survey_id = ? WHERE id = ?", survey, surveyPost);
        mvc.perform(get(POSTS + "/{id}", surveyPost)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.link.type").value("SURVEY")).andExpect(jsonPath("$.data.link.id").value(survey));
        mvc.perform(get(POSTS + "/{id}", post)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.link.type").value("PROJECT")).andExpect(jsonPath("$.data.link.id").value(project));
        long other = saveArtist(saveMember(MemberType.ARTIST));
        long foreign = posts.save(new ArtistPost(other, "다른 작가", project, List.of())).getId();
        mvc.perform(get(POSTS + "/{id}", foreign)).andExpect(status().isOk()).andExpect(jsonPath("$.data.link").isEmpty());
        jdbc.update("UPDATE projects SET status = 'TAKEN_DOWN' WHERE id = ?", project);
        mvc.perform(get(POSTS + "/{id}", post)).andExpect(status().isOk()).andExpect(jsonPath("$.data.link").isEmpty());
    }

    @Test
    void feedFiltersFollowedRecentPostsAndReturnsTheFirstThreeOpenItemsWithOwnState() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        String feed = POSTS + "/feed";
        mvc.perform(get(feed)).andExpect(status().isUnauthorized());
        mvc.perform(get(feed).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.followingCount").value(0)).andExpect(jsonPath("$.data.openItems.totalCount").value(0))
                .andExpect(jsonPath("$.data.content").isEmpty());

        long project = saveProject("RECRUITING", 0);
        long artist = jdbc.queryForObject("SELECT artist_id FROM projects WHERE id = ?", Long.class, project);
        long foreignArtist = saveArtist(saveMember(MemberType.ARTIST));
        Member hiddenMember = saveMember(MemberType.ARTIST);
        long hiddenArtist = saveArtist(hiddenMember);
        long earlySurvey = survey(artist, now.plusDays(1));
        long lateSurvey = survey(artist, now.plusDays(3));
        long lastSurvey = survey(artist, now.plusDays(4));
        long foreignSurvey = survey(foreignArtist, now.plusHours(1));
        long hiddenSurvey = survey(hiddenArtist, now.plusHours(2));
        long expired = survey(artist, now.minusHours(1));
        try {
            jdbc.update("UPDATE projects SET funding_end_at = ? WHERE id = ?", now.plusDays(2), project);
            long old = posts.save(new ArtistPost(artist, "8일 전", null, List.of())).getId();
            jdbc.update("UPDATE posts SET created_at = ? WHERE id = ?", now.minusDays(8), old);
            posts.save(new ArtistPost(artist, "이전 소식", null, List.of()));
            long newest = posts.save(new ArtistPost(artist, "최근 소식", project, List.of())).getId();
            posts.save(new ArtistPost(foreignArtist, "팔로우하지 않는 작가", null, List.of()));
            posts.save(new ArtistPost(hiddenArtist, "비공개 작가", null, List.of()));
            mvc.perform(put("/api/v1/artists/{id}/follow", artist).header("Authorization", token)).andExpect(status().isOk());
            mvc.perform(put("/api/v1/artists/{id}/follow", hiddenArtist).header("Authorization", token)).andExpect(status().isOk());
            jdbc.update("UPDATE members SET status = 'WITHDRAWN' WHERE id = ?", hiddenMember.getId());
            mvc.perform(put("/api/v1/surveys/{id}/responses/me", earlySurvey).header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":2}")).andExpect(status().isOk());
            String other = bearer(saveMember(MemberType.FAN));
            mvc.perform(put("/api/v1/surveys/{id}/responses/me", earlySurvey).header("Authorization", other)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":3}")).andExpect(status().isOk());
            jdbc.update("""
                    INSERT INTO participations (project_id, member_id, participation_type, status, country_code, quantity,
                                                boarding_number, payment_method_type, boarded_at, created_at, updated_at)
                    VALUES (?, ?, 'BOARDING', 'BOARDING', 'JP', 1, 19, 'CARD', ?, ?, ?)
                    """, project, fan.getId(), CREATED_AT, CREATED_AT, CREATED_AT);
            mvc.perform(get(feed).param("size", "1").header("Authorization", token)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.followingCount").value(1))
                    .andExpect(jsonPath("$.data.content.length()").value(1))
                    .andExpect(jsonPath("$.data.content[0].postId").value(newest))
                    .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                    .andExpect(jsonPath("$.data.openItems.totalCount").value(4))
                    .andExpect(jsonPath("$.data.openItems.items.length()").value(3))
                    .andExpect(jsonPath("$.data.openItems.items[0].surveyId").value(earlySurvey))
                    .andExpect(jsonPath("$.data.openItems.items[0].respondentCount").value(2))
                    .andExpect(jsonPath("$.data.openItems.items[0].requestedQuantity").value(5))
                    .andExpect(jsonPath("$.data.openItems.items[0].myResponseQuantity").value(2))
                    .andExpect(jsonPath("$.data.openItems.items[1].projectId").value(project))
                    .andExpect(jsonPath("$.data.openItems.items[1].myParticipation.boardingNumber").value(19))
                    .andExpect(jsonPath("$.data.openItems.items[2].surveyId").value(lateSurvey));
        } finally {
            for (long survey : List.of(earlySurvey, lateSurvey, lastSurvey, foreignSurvey, hiddenSurvey, expired)) {
                jdbc.update("UPDATE surveys SET deadline = ? WHERE id = ?", now.minusDays(1), survey);
            }
            jdbc.update("UPDATE projects SET status = 'TAKEN_DOWN' WHERE id = ?", project);
        }
    }

    @Test
    void likeAndUnlikeAreIdempotentUnderConcurrentRequestsAndSeparateFromProjectLikes() throws Exception {
        Member author = saveMember(MemberType.ARTIST);
        long artistId = saveArtist(author);
        long postId = posts.save(new ArtistPost(artistId, "좋아요 테스트", null, List.of())).getId();
        Member fan = saveMember(MemberType.FAN);
        String first = bearer(fan);
        String second = bearer(saveMember(MemberType.FAN));
        jdbc.update("INSERT INTO likes (member_id, target_type, target_id, created_at) VALUES (?, 'PROJECT', ?, ?)",
                fan.getId(), postId, CREATED_AT);
        mvc.perform(put(POSTS + "/{id}/like", postId)).andExpect(status().isUnauthorized());
        mvc.perform(put(POSTS + "/{id}/like", postId).header("Authorization", bearer(author))).andExpect(status().isOk());
        mvc.perform(delete(POSTS + "/{id}/like", postId).header("Authorization", bearer(author))).andExpect(status().isOk());
        mvc.perform(delete(POSTS + "/{id}/like", postId).header("Authorization", first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.likeCount").value(0));
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(3)) {
            var calls = List.of(first, first, second).stream().map(token -> pool.submit(() -> {
                start.await();
                return mvc.perform(put(POSTS + "/{id}/like", postId).header("Authorization", token))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.liked").value(true)).andReturn();
            })).toList();
            start.countDown();
            for (var call : calls) call.get(15, TimeUnit.SECONDS);
        }
        mvc.perform(get(POSTS + "/{id}", postId).header("Authorization", first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.liked").value(true)).andExpect(jsonPath("$.data.likeCount").value(2));
        var cancelTogether = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var cancellations = List.of(first, first).stream().map(token -> pool.submit(() -> {
                cancelTogether.await(5, TimeUnit.SECONDS);
                return mvc.perform(delete(POSTS + "/{id}/like", postId).header("Authorization", token))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.liked").value(false))
                        .andExpect(jsonPath("$.data.likeCount").value(1)).andReturn();
            })).toList();
            for (var cancellation : cancellations) cancellation.get(15, TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM likes WHERE member_id = ? AND target_type = 'PROJECT' AND target_id = ?",
                Long.class, fan.getId(), postId)).isEqualTo(1);
        mvc.perform(get("/api/v1/artists/{id}/posts", artistId).header("Authorization", second)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].liked").value(true)).andExpect(jsonPath("$.data.content[0].likeCount").value(1));
        jdbc.update("UPDATE members SET status = 'WITHDRAWN' WHERE id = ?", author.getId());
        mvc.perform(put(POSTS + "/{id}/like", postId).header("Authorization", first)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST404_01"));
    }

    @Test
    void documentsPublicReadsFeedAndLikeOperationsInSwagger() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/posts/{postId}'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/artists/{artistId}/posts'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/posts/feed'].get.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/posts/{postId}/like'].put.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/posts/{postId}/like'].delete.responses['404']").exists())
                .andExpect(jsonPath("$.components.schemas.PostLikeResponse.properties.likeCount.example").value(12))
                .andExpect(jsonPath("$.components.schemas.PostFeedOpenProject.properties.myParticipation").exists());
    }

    private long saveArtist(Member member) {
        jdbc.update("""
                INSERT INTO artists (member_id, artist_name, follower_count, is_verified, created_at, updated_at)
                VALUES (?, ?, 0, true, ?, ?)
                """, member.getId(), member.getNickname(), CREATED_AT, CREATED_AT);
        return jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, member.getId());
    }

    private long survey(long artist, LocalDateTime deadline) {
        return surveys.save(Survey.open(artists.findById(artist).orElseThrow(), "단청 호랑이 수요조사", "KEYRING",
                List.of(), List.of(new Survey.PriceTier(1, 12000)), 5, 120000, deadline, null, null)).getId();
    }
}
