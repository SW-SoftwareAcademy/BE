package com.jogakbo.domain.project;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class QaOpenApiIntegrationTest extends ProjectFeatureTestSupport {
    @Autowired ObjectMapper json;
    @Test void publishesAllNewOperationsAndNonCollidingRequestResponseSchemas()throws Exception {
        var response=mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn();
        JsonNode doc=json.readTree(response.getResponse().getContentAsString()),paths=doc.path("paths"),schemas=doc.at("/components/schemas");
        for(String method:new String[]{"get","put","delete"})assertThat(paths.path("/api/v1/artist-waits").has(method)).isTrue();
        for(String method:new String[]{"get","post"})assertThat(paths.path("/api/v1/participations/{participationId}/review").has(method)).isTrue();
        assertThat(paths.path("/api/v1/artists/me/surveys/{surveyId}/early-closure").has("post")).isTrue();
        assertThat(paths.path("/api/v1/admin/settlements/{settlementId}/hold-release").has("post")).isTrue();
        assertThat(schemas.path("ArtistWaitResponse").path("properties").has("count")).isTrue();
        assertThat(schemas.path("ReviewSubmissionState").path("properties").has("canWrite")).isTrue();
        assertThat(schemas.path("ReviewSubmissionCreate").at("/properties/content/minLength").asInt()).isEqualTo(10);
        assertThat(schemas.path("ReviewSubmissionCreate").at("/properties/content/maxLength").asInt()).isEqualTo(500);
        assertThat(schemas.path("ArtistSettlementRow").path("properties").has("projectDisplayState")).isTrue();
        assertThat(schemas.path("StudioProjectItem").path("properties").has("decisionRequired")).isTrue();
    }
}
