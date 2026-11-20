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

import java.time.LocalDateTime;
import java.util.List;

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
        long survey = survey(artist, LocalDateTime.now().plusDays(2));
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
