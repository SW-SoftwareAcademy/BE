package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.survey.entity.Survey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import java.time.LocalDateTime;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SurveyEarlyClosureIntegrationTest extends ProjectLifecycleTestSupport {
    @Autowired com.jogakbo.domain.survey.repository.SurveyRepository surveys;
    @Autowired com.jogakbo.domain.artist.repository.ArtistRepository artists;
    @Test void earlyClosureKeepsResponsesRejectsNewResponsesAndSupportsReplayAndOwnership() throws Exception {
        long project=saveProject("RECRUITING",0);
        long artistId=jdbc.queryForObject("select artist_id from projects where id=?",Long.class,project);
        var survey=surveys.save(Survey.open(artists.findById(artistId).orElseThrow(),"조기마감 테스트","KEYRING",List.of(),
                List.of(new Survey.PriceTier(1,1000)),10,100000,LocalDateTime.now().plusDays(2),null,null));
        long id=survey.getId();String owner=owner(project),fan=bearer(saveMember(MemberType.FAN)),path="/api/v1/artists/me/surveys/"+id;
        mvc.perform(put("/api/v1/surveys/"+id+"/responses/me").header("Authorization",fan).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":3}"))
                .andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization",owner)).andExpect(jsonPath("$.data.allowedActions",org.hamcrest.Matchers.hasItem("CLOSE_EARLY")));
        mvc.perform(post(path+"/early-closure").header("Authorization",owner(saveProject("RECRUITING",0))).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}"))
                .andExpect(status().isNotFound());
        for(int i=0;i<2;i++)mvc.perform(post(path+"/early-closure").header("Authorization",owner).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1)).andExpect(jsonPath("$.data.requestedQuantity").value(3));
        mvc.perform(get(path).header("Authorization",owner)).andExpect(jsonPath("$.data.closed").value(true))
                .andExpect(jsonPath("$.data.allowedActions",org.hamcrest.Matchers.hasItems("OPEN_PROJECT","CANCEL")));
        assertThat(jdbc.queryForObject("select count(*) from survey_responses where survey_id=?",Long.class,id)).isEqualTo(1);
        mvc.perform(put("/api/v1/surveys/"+id+"/responses/me").header("Authorization",fan).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":4}"))
                .andExpect(status().isConflict());
        mvc.perform(post(path+"/early-closure").header("Authorization",owner).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":99}"))
                .andExpect(status().isConflict());
    }
}
