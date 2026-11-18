package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProjectLikeIntegrationTest extends ProjectFeatureTestSupport {
    private static final String LIKE = PROJECTS + "/{projectId}/like";

    @Test
    void changesTheCountOnlyWhenTheFansProjectLikeChanges() throws Exception {
        long projectId = saveProject("RECRUITING", 7);
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        String other = bearer(saveMember(MemberType.FAN));
        jdbc.update("INSERT INTO likes (member_id, target_type, target_id, created_at) VALUES (?, 'POST', ?, ?)",
                fan.getId(), projectId, CREATED_AT);

        for (int request = 0; request < 2; request++) {
            mvc.perform(put(LIKE, projectId).header("Authorization", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.projectId").value(projectId))
                    .andExpect(jsonPath("$.data.liked").value(true))
                    .andExpect(jsonPath("$.data.likeCount").value(8));
        }

        mvc.perform(get(PROJECTS + "/{id}", projectId).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.liked").value(true));
        mvc.perform(get(PROJECTS + "/{id}", projectId).header("Authorization", other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.liked").value(false));
        mvc.perform(get(PROJECTS + "/{id}", projectId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.liked").value(false));

        mvc.perform(delete(LIKE, projectId).header("Authorization", other))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.likeCount").value(8));
        for (int request = 0; request < 2; request++) {
            mvc.perform(delete(LIKE, projectId).header("Authorization", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.liked").value(false))
                    .andExpect(jsonPath("$.data.likeCount").value(7));
        }
        assertThat(jdbc.queryForObject("SELECT target_type FROM likes WHERE member_id = ? AND target_id = ?",
                String.class, fan.getId(), projectId)).isEqualTo("POST");
    }

    @Test
    void serializesConcurrentRetriesAndDifferentFansAgainstTheSameCounter() throws Exception {
        long id = saveProject("RECRUITING", 0);
        String first = bearer(saveMember(MemberType.FAN));
        String second = bearer(saveMember(MemberType.FAN));
        runConcurrently(List.of(put(LIKE, id).header("Authorization", first),
                put(LIKE, id).header("Authorization", second),
                put(LIKE, id).header("Authorization", first),
                put(LIKE, id).header("Authorization", second)));
        verifyCount(id, 2);

        runConcurrently(List.of(delete(LIKE, id).header("Authorization", first),
                put(LIKE, id).header("Authorization", first),
                delete(LIKE, id).header("Authorization", second),
                delete(LIKE, id).header("Authorization", second)));
        int stored = jdbc.queryForObject("SELECT like_count FROM projects WHERE id = ?", Integer.class, id);
        assertThat(stored).isBetween(0, 1);
        verifyCount(id, stored);
    }

    @Test
    void requiresAFanAndRejectsProjectsWithoutVisibleContent() throws Exception {
        long id = saveProject("RECRUITING", 0);
        long hidden = saveProject("TAKEN_DOWN", 0);
        String fan = bearer(saveMember(MemberType.FAN));
        String artist = bearer(saveMember(MemberType.ARTIST));
        for (var request : List.of(put(LIKE, id), delete(LIKE, id))) {
            mvc.perform(request).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401"));
            mvc.perform(request.header("Authorization", artist))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH403"));
        }
        for (var request : List.of(put(LIKE, hidden), delete(LIKE, hidden), put(LIKE, Long.MAX_VALUE))) {
            mvc.perform(request.header("Authorization", fan))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PROJECT404_01"));
        }
    }

    private void verifyCount(long id, int expected) {
        assertThat(jdbc.queryForObject("SELECT like_count FROM projects WHERE id = ?", Integer.class, id))
                .isEqualTo(expected);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM likes WHERE target_type = 'PROJECT' AND target_id = ?",
                Integer.class, id)).isEqualTo(expected);
    }

    private void runConcurrently(List<MockHttpServletRequestBuilder> requests) throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(requests.size())) {
            List<Future<?>> results = new ArrayList<>();
            for (var request : requests) {
                results.add(executor.submit(() -> {
                    assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                    mvc.perform(request).andExpect(status().isOk());
                    return null;
                }));
            }
            start.countDown();
            for (var result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        }
    }
}
