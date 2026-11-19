package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProjectShipmentIntegrationTest extends ProjectLifecycleTestSupport {
    @Test
    void shipsOnlyThePaidCountryTicketsFinishesAfterAllDestinationsAndReplaysSameResult() throws Exception {
        long id = saveProject("PRODUCTION", 0);
        String owner = owner(id);
        var japan = saveMember(MemberType.FAN);
        var usa = saveMember(MemberType.FAN);
        long jpTicket = paidTicket(id, japan, "JP", 1, "PRODUCTION");
        long usTicket = paidTicket(id, usa, "US", 2, "PRODUCTION");
        destination(id, "JP", 1);
        destination(id, "US", 1);
        destination(id, "PH", 0);
        mvc.perform(ship(owner, id, "JP", "first", 0, "JP-TRACK")).andExpect(status().isConflict());
        jdbc.update("UPDATE projects SET sample_completed_at = ? WHERE id = ?", CREATED_AT, id);
        mvc.perform(ship(owner(saveProject("PRODUCTION", 0)), id, "JP", "first", 0, "JP-TRACK"))
                .andExpect(status().isNotFound());
        mvc.perform(ship(owner, id, "JP", "first", 0, "JP-TRACK"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.projectStatus").value("PRODUCTION"))
                .andExpect(jsonPath("$.data.affectedParticipationCount").value(1));
        long version = jdbc.queryForObject("SELECT version FROM projects WHERE id = ?", Long.class, id);
        mvc.perform(ship(owner, id, "US", "second", 0, "US-TRACK")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/participations/{id}", jpTicket).header("Authorization", bearer(japan)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("SHIPPED"))
                .andExpect(jsonPath("$.data.delivery.trackingNumber").value("JP-TRACK"));
        mvc.perform(get("/api/v1/participations/{id}", usTicket).header("Authorization", bearer(usa)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PRODUCTION"));
        mvc.perform(ship(owner, id, "US", "second", version, "US-TRACK"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.allCountriesShipped").value(true))
                .andExpect(jsonPath("$.data.projectStatus").value("SHIPPED"));
        mvc.perform(ship(owner, id, "JP", "first", 0, "JP-TRACK"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.projectStatus").value("PRODUCTION"));
        mvc.perform(ship(owner, id, "JP", "first", 0, "CHANGED")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/notifications").header("Authorization", bearer(japan)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].target.id").value(jpTicket));
    }

    private MockHttpServletRequestBuilder ship(String owner, long id, String country, String key, long version,
                                               String trackingNumber) throws Exception {
        return post(PROJECTS + "/{id}/countries/{country}/shipment", id, country).header("Authorization", owner)
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("expectedVersion", version, "carrier", "EMS",
                        "trackingNumber", trackingNumber, "trackingUrl", "https://example.test/tracking")));
    }
}
