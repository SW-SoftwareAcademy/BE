package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BoardingReviewIntegrationTest extends ProjectFeatureTestSupport {
    static final String READ = "/api/v1/artists/{id}/reviews";
    static final String HELPFUL = "/api/v1/reviews/{id}/helpful";
    @Autowired ObjectMapper json;

    @Test
    void sharesAnArtistsReviewsAcrossProjectsAndSummarizesAllPages() throws Exception {
        long firstProject = saveProject("SHIPPED", 0);
        long secondProject = saveProject("SHIPPED", 0);
        long artist = artist(firstProject);
        jdbc.update("UPDATE projects SET artist_id = ?, image_urls = %s WHERE id = ?".formatted(jsonParameter()),
                artist, "[\"https://example.test/ship.png\"]", secondProject);
        Member author = saveMember(MemberType.FAN);
        long first = review(firstProject, author, "만족해요", "잘 지켰어요");
        long second = review(secondProject, author, "만족해요", "조금 늦었어요");
        long latest = review(firstProject, saveMember(MemberType.FAN), "기대와 달라요", "잘 지켰어요");
        // Same timestamp: ID breaks the tie. The summary must not depend on the selected page.
        mvc.perform(get(READ, artist).param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.totalCount").value(3))
                .andExpect(jsonPath("$.data.summary.goods.topLabel").value("만족해요"))
                .andExpect(jsonPath("$.data.summary.goods.topRatio").value(67))
                .andExpect(jsonPath("$.data.summary.goods.distribution[1].ratio").value(33))
                .andExpect(jsonPath("$.data.summary.schedule.topRatio").value(67))
                .andExpect(jsonPath("$.data.summary.communication.topRatio").value(100))
                .andExpect(jsonPath("$.data.content[0].reviewId").value(latest))
                .andExpect(jsonPath("$.data.content[1].reviewId").value(second))
                .andExpect(jsonPath("$.data.content[1].reviewer.nickname").value(author.getNickname()))
                .andExpect(jsonPath("$.data.content[1].reviewer.profileImageUrl").isEmpty())
                .andExpect(jsonPath("$.data.content[1].reviewer.participationCount").value(2))
                .andExpect(jsonPath("$.data.content[1].reviewer.reviewCount").value(2))
                .andExpect(jsonPath("$.data.content[1].project.projectId").value(secondProject))
                .andExpect(jsonPath("$.data.content[1].project.thumbnailUrl").value("https://example.test/ship.png"))
                .andExpect(jsonPath("$.data.content[1].ratings.schedule").value("조금 늦었어요"))
                .andExpect(jsonPath("$.data.content[1].content").value("보존할 후기\n둘째 줄"))
                .andExpect(jsonPath("$.data.content[1].helpful").value(false))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(3))
                .andExpect(jsonPath("$.data.pageInfo.totalPages").value(2));
        mvc.perform(get(READ, artist).param("projectId", Long.toString(firstProject)).param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.summary.totalCount").value(2))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].reviewId").value(latest));
        mvc.perform(get(READ, artist).param("projectId", Long.toString(secondProject)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.summary.totalCount").value(1))
                .andExpect(jsonPath("$.data.content[0].reviewId").value(second));
        mvc.perform(get(READ, artist).param("projectId", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get(READ, artist).param("page", "1").param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].reviewId").value(first))
                .andExpect(jsonPath("$.data.summary.totalCount").value(3));
        mvc.perform(get(READ, artist).param("page", "4").param("size", "2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty()).andExpect(jsonPath("$.data.summary.totalCount").value(3));
    }

    @Test
    void localizesKnownRatingPhrasesAndKeepsUnknownOnes() throws Exception {
        long project = saveProject("SHIPPED", 0);
        review(project, saveMember(MemberType.FAN), "만족해요", "잘 지켰어요");
        long artist = artist(project);
        mvc.perform(get(READ, artist).param("lang", "ja")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.goods.topLabel").value("満足しています"))
                .andExpect(jsonPath("$.data.summary.schedule.distribution[0].label").value("予定どおりでした"))
                .andExpect(jsonPath("$.data.content[0].ratings.goods").value("満足しています"))
                .andExpect(jsonPath("$.data.content[0].ratings.schedule").value("予定どおりでした"));
        for (String lang : List.of("en", "fil")) {
            mvc.perform(get(READ, artist).param("lang", lang)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.summary.goods.distribution[0].label").value("Satisfied"))
                    .andExpect(jsonPath("$.data.content[0].ratings.schedule").value("On schedule"));
        }
        Member japanese = saveMember(MemberType.FAN);
        jdbc.update("UPDATE members SET preferred_language = 'ja' WHERE id = ?", japanese.getId());
        mvc.perform(get(READ, artist).header("Authorization", bearer(japanese))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].ratings.goods").value("満足しています"));
        mvc.perform(get(READ, artist)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].ratings.goods").value("만족해요"));
        review(project, saveMember(MemberType.FAN), "LEGACY_CUSTOM", "기존 문구");
        mvc.perform(get(READ, artist).param("lang", "en")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].ratings.goods").value("LEGACY_CUSTOM"))
                .andExpect(jsonPath("$.data.content[0].ratings.schedule").value("기존 문구"));
    }

    @Test
    void returnsAnEmptySummaryAndStableTieOrderWithoutInventingRatingOptions() throws Exception {
        long project = saveProject("SHIPPED", 0);
        mvc.perform(get(READ, artist(project))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.totalCount").value(0))
                .andExpect(jsonPath("$.data.summary.goods.topLabel").isEmpty())
                .andExpect(jsonPath("$.data.summary.goods.topRatio").value(0))
                .andExpect(jsonPath("$.data.summary.goods.distribution").isEmpty())
                .andExpect(jsonPath("$.data.content").isEmpty()).andExpect(jsonPath("$.data.pageInfo.size").value(20));
        review(project, saveMember(MemberType.FAN), "LEGACY_CUSTOM", "가");
        review(project, saveMember(MemberType.FAN), "기존 문구", "나");
        mvc.perform(get(READ, artist(project))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.schedule.topLabel").value("가"))
                .andExpect(jsonPath("$.data.summary.schedule.topRatio").value(50))
                .andExpect(jsonPath("$.data.summary.goods.distribution.length()").value(2));
    }

    @Test
    void validatesPagesAndHidesMissingOrNonpublicArtists() throws Exception {
        long project = saveProject("SHIPPED", 0);
        for (String page : List.of("-1", "abc", "2147483648")) {
            mvc.perform(get(READ, artist(project)).param("page", page)).andExpect(status().isBadRequest());
        }
        for (String size : List.of("0", "101", "abc")) {
            mvc.perform(get(READ, artist(project)).param("size", size)).andExpect(status().isBadRequest());
        }
        mvc.perform(get(READ, Long.MAX_VALUE)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ARTIST404_01"));
        jdbc.update("UPDATE members SET artist_status = 'PENDING' WHERE id = (SELECT member_id FROM artists WHERE id = ?)", artist(project));
        mvc.perform(get(READ, artist(project))).andExpect(status().isNotFound());
    }

    @Test
    void personalizesOnlyTheCurrentFansHelpfulStateAndKeepsOtherLikeNamespaces() throws Exception {
        long project = saveProject("SHIPPED", 9);
        long id = review(project, saveMember(MemberType.FAN), "만족해요", "잘 지켰어요");
        String mine = bearer(saveMember(MemberType.FAN));
        String other = bearer(saveMember(MemberType.FAN));
        change(mine, id, true, 1);
        change(mine, id, true, 1);
        mvc.perform(get(READ, artist(project)).header("Authorization", mine)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].helpful").value(true));
        mvc.perform(get(READ, artist(project)).header("Authorization", other)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].helpful").value(false));
        mvc.perform(get(READ, artist(project)).header("Authorization", "Bearer invalid")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].helpful").value(false));
        change(other, id, false, 1);
        change(other, id, true, 2);
        change(mine, id, false, 1);
        change(mine, id, false, 1);
        verifyCount(id, 1);
        assertThat(jdbc.queryForObject("SELECT like_count FROM projects WHERE id = ?", Integer.class, project)).isEqualTo(9);
    }

    @Test
    void requiresActiveUserAuthenticationAndRejectsOwnPutButAllowsOwnDelete() throws Exception {
        long project = saveProject("SHIPPED", 0);
        Member author = saveMember(MemberType.FAN);
        long id = review(project, author, "만족해요", "잘 지켰어요");
        String own = bearer(author);
        mvc.perform(put(HELPFUL, id).header("Authorization", own)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REVIEW409_01"));
        change(own, id, false, 0);
        String artist = bearer(saveMember(MemberType.ARTIST));
        Member withdrawnFan = saveMember(MemberType.FAN);
        String withdrawn = bearer(withdrawnFan);
        jdbc.update("UPDATE members SET status = 'WITHDRAWN' WHERE id = ?", withdrawnFan.getId());
        for (boolean add : List.of(true, false)) {
            mvc.perform(request(add, id)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
            mvc.perform(request(add, id).header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
            mvc.perform(request(add, id).header("Authorization", withdrawn)).andExpect(status().isUnauthorized());
            mvc.perform(request(add, id).header("Authorization", artist)).andExpect(status().isOk());
        }
        verifyCount(id, 0);
    }

    @Test
    void rejectsMissingOrHiddenReviewsWithoutChangingStoredData() throws Exception {
        long project = saveProject("TAKEN_DOWN", 0);
        long id = review(project, saveMember(MemberType.FAN), "만족해요", "잘 지켰어요");
        String fan = bearer(saveMember(MemberType.FAN));
        for (long target : List.of(id, Long.MAX_VALUE)) for (boolean add : List.of(true, false)) {
            mvc.perform(request(add, target).header("Authorization", fan)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("REVIEW404_01"));
        }
        mvc.perform(get(READ, artist(project))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.totalCount").value(0));
        assertThat(jdbc.queryForObject("SELECT content FROM reviews WHERE id = ?", String.class, id)).isEqualTo("보존할 후기\n둘째 줄");
    }

    @Test
    void serializesDuplicatePutsFromOneFan() throws Exception {
        long id = review(saveProject("SHIPPED", 0), saveMember(MemberType.FAN), "만족해요", "잘 지켰어요");
        String fan = bearer(saveMember(MemberType.FAN));
        concurrent(List.of(request(true, id).header("Authorization", fan), request(true, id).header("Authorization", fan),
                request(true, id).header("Authorization", fan), request(true, id).header("Authorization", fan)));
        verifyCount(id, 1);
        concurrent(List.of(request(false, id).header("Authorization", fan), request(false, id).header("Authorization", fan)));
        verifyCount(id, 0);
    }

    @Test
    void serializesDifferentFansAndMixedPutDeleteWithoutLosingCounters() throws Exception {
        long id = review(saveProject("SHIPPED", 0), saveMember(MemberType.FAN), "만족해요", "잘 지켰어요");
        var fans = List.of(bearer(saveMember(MemberType.FAN)), bearer(saveMember(MemberType.FAN)), bearer(saveMember(MemberType.FAN)));
        concurrent(fans.stream().map(token -> request(true, id).header("Authorization", token)).toList());
        verifyCount(id, 3);
        concurrent(List.of(request(true, id).header("Authorization", fans.getFirst()), request(false, id).header("Authorization", fans.getFirst()),
                request(false, id).header("Authorization", fans.get(1)), request(false, id).header("Authorization", fans.get(1))));
        int stored = jdbc.queryForObject("SELECT helpful_count FROM reviews WHERE id = ?", Integer.class, id);
        assertThat(stored).isBetween(1, 2);
        verifyCount(id, stored);
    }

    @Test
    void isolatesReviewHelpfulFromProjectAndPostLikesWithTheSameId() throws Exception {
        long project = saveProject("SHIPPED", 0);
        long id = review(project, saveMember(MemberType.FAN), "만족해요", "잘 지켰어요");
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        for (String type : List.of("PROJECT", "POST")) jdbc.update("INSERT INTO likes (member_id, target_type, target_id, created_at) VALUES (?, ?, ?, ?)", fan.getId(), type, id, CREATED_AT);
        change(token, id, false, 0);
        change(token, id, true, 1);
        change(token, id, false, 0);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM likes WHERE member_id = ? AND target_id = ?", Integer.class, fan.getId(), id)).isEqualTo(2);
    }

    @Test
    void documentsAllThreeApisAndOptionalReadAuthentication() throws Exception {
        var root = json.readTree(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        var read = root.path("paths").path("/api/v1/artists/{artistId}/reviews").path("get");
        assertThat(read.path("security").toString()).contains("{}", "Bearer Authentication");
        assertThat(read.path("description").asText()).contains("size=2", "공동제작", "전체 공개 후기");
        var path = root.path("paths").path("/api/v1/reviews/{reviewId}/helpful");
        assertThat(path.path("put").path("responses").has("409")).isTrue();
        assertThat(path.path("delete").path("responses").has("401")).isTrue();
        assertThat(root.path("components").path("schemas").path("ReviewPage").path("properties").has("summary")).isTrue();
    }

    @Test
    void usesTwentyAsTheDefaultPageSizeAndContinuesWithoutRepeatingRows() throws Exception {
        long project = saveProject("SHIPPED", 0);
        Member author = saveMember(MemberType.FAN);
        long first = review(project, author, "만족해요", "잘 지켰어요");
        for (int i = 0; i < 20; i++) review(project, author, "만족해요", "잘 지켰어요");
        mvc.perform(get(READ, artist(project))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(20))
                .andExpect(jsonPath("$.data.pageInfo.size").value(20))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(21))
                .andExpect(jsonPath("$.data.pageInfo.totalPages").value(2))
                .andExpect(jsonPath("$.data.content[0].reviewer.participationCount").value(1));
        mvc.perform(get(READ, artist(project)).param("page", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].reviewId").value(first));
    }

    @Test
    void preservesLegacyCountersAndRatingsWhenOnlyTheCurrentFansRelationChanges() throws Exception {
        long project = saveProject("SHIPPED", 0);
        long id = review(project, saveMember(MemberType.FAN), "LEGACY_GOODS", "LEGACY_SCHEDULE");
        jdbc.update("UPDATE reviews SET helpful_count = 12 WHERE id = ?", id);
        String fan = bearer(saveMember(MemberType.FAN));
        change(fan, id, true, 13);
        change(fan, id, true, 13);
        change(fan, id, false, 12);
        change(fan, id, false, 12);
        mvc.perform(get(READ, artist(project))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].ratings.goods").value("LEGACY_GOODS"))
                .andExpect(jsonPath("$.data.content[0].helpfulCount").value(12))
                .andExpect(jsonPath("$.data.content[0].content").value("보존할 후기\n둘째 줄"));
    }

    @Test
    void rejectsHelpfulWhenTheArtistBecomesNonpublicAndPreservesTheRelation() throws Exception {
        long project = saveProject("SHIPPED", 0);
        long id = review(project, saveMember(MemberType.FAN), "만족해요", "잘 지켰어요");
        String fan = bearer(saveMember(MemberType.FAN));
        change(fan, id, true, 1);
        jdbc.update("UPDATE members SET status = 'WITHDRAWN' WHERE id = (SELECT member_id FROM artists WHERE id = ?)", artist(project));
        for (boolean add : List.of(true, false)) {
            mvc.perform(request(add, id).header("Authorization", fan)).andExpect(status().isNotFound());
        }
        mvc.perform(get(READ, artist(project))).andExpect(status().isNotFound());
        verifyCount(id, 1);
    }

    private long artist(long project) { return jdbc.queryForObject("SELECT artist_id FROM projects WHERE id = ?", Long.class, project); }

    private long review(long project, Member author, String goods, String schedule) {
        int number = jdbc.queryForObject("SELECT count(*) + 1 FROM participations WHERE project_id = ?", Integer.class, project);
        jdbc.update("""
                INSERT INTO participations (project_id, member_id, participation_type, status, country_code, quantity,
                    boarding_number, payment_method_type, boarded_at, created_at, updated_at)
                VALUES (?, ?, 'BOARDING', 'RECEIVED', 'JP', 1, ?, 'CARD', ?, ?, ?)
                """, project, author.getId(), number, CREATED_AT, CREATED_AT, CREATED_AT);
        long ticket = jdbc.queryForObject("SELECT id FROM participations WHERE project_id = ? AND boarding_number = ?", Long.class, project, number);
        jdbc.update("INSERT INTO reviews (participation_id, goods_rating, schedule_rating, communication_rating, content, helpful_count, created_at) VALUES (?, ?, ?, '친절했어요', ?, 0, ?)",
                ticket, goods, schedule, "보존할 후기\n둘째 줄", CREATED_AT);
        return jdbc.queryForObject("SELECT id FROM reviews WHERE participation_id = ?", Long.class, ticket);
    }

    private MockHttpServletRequestBuilder request(boolean add, long id) { return add ? put(HELPFUL, id) : delete(HELPFUL, id); }
    private void change(String token, long id, boolean add, int count) throws Exception {
        mvc.perform(request(add, id).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reviewId").value(id)).andExpect(jsonPath("$.data.helpful").value(add))
                .andExpect(jsonPath("$.data.helpfulCount").value(count));
    }
    private void verifyCount(long id, int count) {
        assertThat(jdbc.queryForObject("SELECT helpful_count FROM reviews WHERE id = ?", Integer.class, id)).isEqualTo(count);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM likes WHERE target_type = 'REVIEW' AND target_id = ?", Integer.class, id)).isEqualTo(count);
    }
    private void concurrent(List<MockHttpServletRequestBuilder> requests) throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(requests.size())) {
            var tasks = new ArrayList<java.util.concurrent.Future<?>>();
            for (var request : requests) tasks.add(executor.submit(() -> {
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                mvc.perform(request).andExpect(status().isOk());
                return null;
            }));
            start.countDown();
            for (var task : tasks) task.get(30, TimeUnit.SECONDS);
        }
    }
}
