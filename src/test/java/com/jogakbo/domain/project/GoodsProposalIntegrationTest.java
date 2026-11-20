package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GoodsProposalIntegrationTest extends ProjectLifecycleTestSupport {
    private static final String MY_PROPOSALS = "/api/v1/members/me/proposals";
    @Autowired ArtistPostRepository posts;

    @Test
    void submitsWorkReferenceOrTextAndReportsTheFansOwnHistoryAndCount() throws Exception {
        long artist = saveArtist(saveMember(MemberType.ARTIST));
        String fan = bearer(saveMember(MemberType.FAN));
        String another = bearer(saveMember(MemberType.FAN));
        long postId = posts.save(new ArtistPost(artist, "달토끼", null, List.of())).getId();
        long first = submit(fan, artist, Map.of("goodsType", "KEYRING", "message", "달토끼 키링",
                "referencePostId", postId, "priceRange", "FROM_5_TO_15"));
        long latest = submit(fan, artist, Map.of("goodsType", "POSTCARD", "message", "단청 엽서", "referenceText", "단청 그림"));
        submit(another, artist, Map.of("goodsType", "KEYRING", "message", "다른 팬의 제안"));
        assertThat(jdbc.queryForObject("SELECT price_currency FROM goods_proposals WHERE id = ?", String.class, first)).isEqualTo("USD");
        assertThat(jdbc.queryForObject("SELECT price_currency FROM goods_proposals WHERE id = ?", String.class, latest)).isNull();
        mvc.perform(get(MY_PROPOSALS).param("size", "1").header("Authorization", fan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].proposalId").value(latest));
        mvc.perform(get(MY_PROPOSALS).param("page", "1").param("size", "1").header("Authorization", fan))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].proposalId").value(first))
                .andExpect(jsonPath("$.data.content[0].artist.artistId").value(artist))
                .andExpect(jsonPath("$.data.content[0].status").value("SENT"));
        mvc.perform(get("/api/v1/members/me").header("Authorization", fan)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.proposalCount").value(2));
    }

    @Test
    void rejectsMissingAuthNonFansForeignWorksAndInvalidFields() throws Exception {
        Member artistMember = saveMember(MemberType.ARTIST);
        long artist = saveArtist(artistMember);
        long otherArtist = saveArtist(saveMember(MemberType.ARTIST));
        long postId = posts.save(new ArtistPost(otherArtist, "다른 작가 작품", null, List.of())).getId();
        String token = bearer(saveMember(MemberType.FAN));
        var valid = Map.of("goodsType", "KEYRING", "message", "제안");
        mvc.perform(post("/api/v1/artists/{id}/proposals", artist).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(valid))).andExpect(status().isUnauthorized());
        mvc.perform(create(bearer(artistMember), artist, valid)).andExpect(status().isForbidden());
        mvc.perform(create(token, Long.MAX_VALUE, valid)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ARTIST404_01"));
        mvc.perform(create(token, artist, Map.of("goodsType", "KEYRING", "message", "제안", "referencePostId", postId)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("POST404_01"));
        mvc.perform(create(token, artist, Map.of("goodsType", "KEYRING", "message", "제안", "referencePostId", postId,
                "referenceText", "두 가지 입력"))).andExpect(status().isBadRequest());
        mvc.perform(create(token, artist, Map.of("goodsType", "KEYRING", "message", "가".repeat(201))))
                .andExpect(status().isBadRequest());
    }

    private long saveArtist(Member member) {
        jdbc.update("""
                INSERT INTO artists (member_id, artist_name, follower_count, is_verified, created_at, updated_at)
                VALUES (?, ?, 0, true, ?, ?)
                """, member.getId(), member.getNickname(), CREATED_AT, CREATED_AT);
        return jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, member.getId());
    }

    private long submit(String token, long artist, Map<String, ?> request) throws Exception {
        var response = mvc.perform(create(token, artist, request)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("SENT")).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).at("/data/proposalId").asLong();
    }

    private MockHttpServletRequestBuilder create(String token, long artist, Map<String, ?> request) throws Exception {
        return post("/api/v1/artists/{id}/proposals", artist).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request));
    }
}
