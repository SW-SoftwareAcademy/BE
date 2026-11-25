package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.post.entity.ArtistPost;
import com.jogakbo.domain.post.repository.ArtistPostRepository;
import com.jogakbo.domain.notification.service.NotificationPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doCallRealMethod;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FulfillmentFlowIntegrationTest extends ProjectLifecycleTestSupport {
    @Autowired ArtistPostRepository posts;
    @MockitoSpyBean NotificationPublisher notifications;

    @Test
    void shipmentAndNoticeRollBackTogetherAndRetryCanComplete() throws Exception {
        long id = ready();
        String artist = owner(id);
        long ticket = paidTicket(id, saveMember(MemberType.FAN), "JP", 1, "PRODUCTION");
        doThrow(new IllegalStateException("isolated notification failure")).when(notifications).publish(anyLong(), any(), any());
        mvc.perform(ship(artist, id, "JP", "rollback", 0, "EMS", "EE000000000KR", null)).andExpect(status().isInternalServerError());
        assertThat(jdbc.queryForObject("SELECT status FROM participations WHERE id=?", String.class, ticket)).isEqualTo("PRODUCTION");
        assertThat(jdbc.queryForObject("SELECT shipped_at FROM project_countries WHERE project_id=? AND country_code='JP'",
                java.sql.Timestamp.class, id)).isNull();
        assertThat(version(id)).isZero();
        assertThat(noticeCount(ticket)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from settlements where project_id=?",Long.class,id)).isZero();
        doCallRealMethod().when(notifications).publish(anyLong(), any(), any());
        mvc.perform(ship(artist, id, "JP", "rollback", 0, "EMS", "EE000000000KR", null)).andExpect(status().isOk());
        assertThat(noticeCount(ticket)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from settlements where project_id=?",Long.class,id)).isEqualTo(1);
    }

    @Test
    void requiresSampleEvenAfterProductionCompletionAndReportsOnlyEligibleCountryTotals() throws Exception {
        long id = saveProject("PRODUCTION", 0);
        String artist = owner(id);
        destination(id, "JP", 4);
        paidTicket(id, saveMember(MemberType.FAN), "JP", 1, "PRODUCTION");
        long two = paidTicket(id, saveMember(MemberType.FAN), "JP", 2, "PRODUCTION");
        jdbc.update("UPDATE participations SET quantity=2 WHERE id=?", two);
        ticketWithPayment(id, saveMember(MemberType.FAN), "JP", 3, "PRODUCTION", "WAITING");
        paidTicket(id, saveMember(MemberType.FAN), "JP", 4, "CANCELLED");
        jdbc.update("UPDATE projects SET production_completed_at=? WHERE id=?", CREATED_AT, id);
        mvc.perform(get("/api/v1/artists/me/projects/{id}", id).header("Authorization", artist))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.production.canShip").value(false))
                .andExpect(jsonPath("$.data.countries[0].shipmentParticipantCount").value(2))
                .andExpect(jsonPath("$.data.countries[0].shipmentQuantity").value(3))
                .andExpect(jsonPath("$.data.allowedActions").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("SHIP_COUNTRY"))))
                .andExpect(jsonPath("$.data.allowedActions").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("COMPLETE_PRODUCTION"))));
        mvc.perform(ship(artist, id, "JP", "sample-required", 0, "EMS", "EE000000000KR", null))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE target_id IN (SELECT id FROM participations WHERE project_id=?)",
                Long.class, id)).isZero();
    }

    @Test
    void keepsInternationalLinkSeparateFromUnobservedLocalDeliveryAndReceiptMovesOnlyOwnersTicket() throws Exception {
        long id = ready();
        String artist = owner(id);
        var fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        String other = bearer(saveMember(MemberType.FAN));
        long ticket = paidTicket(id, fan, "JP", 1, "PRODUCTION");
        mvc.perform(post("/api/v1/participations/{id}/receipt", ticket).header("Authorization", token))
                .andExpect(status().isConflict());
        mvc.perform(ship(artist, id, "JP", "international", 0, "EMS", "ee 000000000 kr", null)).andExpect(status().isOk());
        var result = mvc.perform(get("/api/v1/participations/{id}", ticket).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.delivery.leg").value("INTERNATIONAL"))
                .andExpect(jsonPath("$.data.delivery.trackingUrl").value(org.hamcrest.Matchers.endsWith("POST_CODE=EE000000000KR")))
                .andExpect(jsonPath("$.data.delivery.localDelivery").isEmpty())
                .andExpect(jsonPath("$.data.delivery.arrivedAtHub").isEmpty()).andReturn();
        var timeline = json.readTree(result.getResponse().getContentAsString()).at("/data/timeline");
        for (var step : timeline) {
            if (List.of("DEPARTED", "SHIPPED").contains(step.path("step").asText())) assertThat(step.path("date").isNull()).isFalse();
            if (List.of("ARRIVED_AT_HUB", "LOCAL_DELIVERY").contains(step.path("step").asText())) {
                assertThat(step.path("date").isNull()).isTrue();
                assertThat(step.path("current").asBoolean()).isFalse();
            }
        }
        mvc.perform(get("/api/v1/participations/{id}", ticket).header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/participations/{id}/receipt", ticket).header("Authorization", other)).andExpect(status().isNotFound());
        String first = receive(token, ticket);
        assertThat(receive(token, ticket)).isEqualTo(first);
        mvc.perform(get("/api/v1/participations/me").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.counts.total").value(0));
        mvc.perform(get("/api/v1/participations/me").param("tab", "PAST").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.counts.RECEIVED").value(1));
        assertThat(noticeCount(ticket)).isEqualTo(1);
    }

    @Test
    void concurrentShipmentRetriesAndReceiptPreserveOneNoticeAndTimestamp() throws Exception {
        long id = ready();
        String artist = owner(id);
        var fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long ticket = paidTicket(id, fan, "JP", 1, "PRODUCTION");
        var shipment = parallel(
                () -> httpStatus(ship(artist, id, "JP", "retry", 0, "EMS", "EE000000000KR", null)),
                () -> httpStatus(ship(artist, id, "JP", "retry", 0, "EMS", "EE000000000KR", null)));
        assertThat(shipment).containsExactly(200, 200);
        assertThat(noticeCount(ticket)).isEqualTo(1);
        var receipts = parallel(() -> receive(token, ticket), () -> receive(token, ticket));
        assertThat(receipts.get(0)).isEqualTo(receipts.get(1));
        mvc.perform(ship(artist, id, "JP", "retry", 0, "EMS", "EE000000000KR", null)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT status FROM participations WHERE id=?", String.class, ticket)).isEqualTo("RECEIVED");
        assertThat(noticeCount(ticket)).isEqualTo(1);
    }

    @Test
    void competingCountriesRequireFreshVersionAndFinishOnlyEligibleDestinations() throws Exception {
        long id = ready();
        destination(id, "US", 1);
        destination(id, "PH", 1);
        String artist = owner(id);
        long jp = paidTicket(id, saveMember(MemberType.FAN), "JP", 1, "PRODUCTION");
        long us = paidTicket(id, saveMember(MemberType.FAN), "US", 2, "PRODUCTION");
        ticketWithPayment(id, saveMember(MemberType.FAN), "PH", 3, "PRODUCTION", "REFUNDED");
        var results = parallel(() -> httpStatus(ship(artist, id, "JP", "jp", 0, "EMS", "EE000000000KR", null)),
                () -> httpStatus(ship(artist, id, "US", "us", 0, "Other", "US-TEST", "https://example.test/custom")));
        assertThat(results).containsExactlyInAnyOrder(200, 409);
        String remaining = results.get(0) == 200 ? "US" : "JP";
        mvc.perform(ship(artist, id, remaining, "fresh", version(id), "Other", "TEST", null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.allCountriesShipped").value(true));
        assertThat(noticeCount(jp)).isEqualTo(1);
        assertThat(noticeCount(us)).isEqualTo(1);
    }

    @Test
    void rejectsUnauthorizedInvalidAndConflictingShipmentWithoutOverwritingStoredValues() throws Exception {
        long id = ready();
        String artist = owner(id);
        var fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long ticket = paidTicket(id, fan, "JP", 1, "PRODUCTION");
        mvc.perform(ship(token, id, "JP", "x", 0, "EMS", "TEST", null)).andExpect(status().isForbidden());
        mvc.perform(ship(owner(saveProject("PRODUCTION", 0)), id, "JP", "x", 0, "EMS", "TEST", null))
                .andExpect(status().isNotFound());
        mvc.perform(ship(artist, id, "ZZ", "x", 0, "EMS", "TEST", null)).andExpect(status().isNotFound());
        mvc.perform(ship(artist, id, "JP", "x", 0, "EMS", "TEST", "javascript:alert(1)")).andExpect(status().isBadRequest());
        mvc.perform(ship(artist, id, "JP", "x", 0, "EMS", "TEST", "https://user:pass@example.test")).andExpect(status().isBadRequest());
        mvc.perform(ship(artist, id, "JP", "x", 0, "EMS", "EE000000000KR", "https://example.test/custom"))
                .andExpect(status().isOk());
        mvc.perform(ship(artist, id, "JP", "x", 0, "EMS", "CHANGED", null)).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/participations/{id}", ticket).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.delivery.trackingNumber").value("EE000000000KR"))
                .andExpect(jsonPath("$.data.delivery.trackingUrl").value("https://example.test/custom"));
    }

    @Test
    void latestProjectPostCannotLeakOtherProjectsOrOtherArtistsPosts() throws Exception {
        long id = ready();
        long otherProject = ready();
        var fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long ticket = paidTicket(id, fan, "JP", 1, "PRODUCTION");
        Long artistId = jdbc.queryForObject("SELECT artist_id FROM projects WHERE id=?", Long.class, id);
        Long otherArtistId = jdbc.queryForObject("SELECT artist_id FROM projects WHERE id=?", Long.class, otherProject);
        posts.save(new ArtistPost(artistId, "this project", id, List.of("https://example.test/sample.png")));
        posts.save(new ArtistPost(artistId, "other project", otherProject, List.of()));
        posts.save(new ArtistPost(otherArtistId, "wrong owner", id, List.of()));
        posts.save(new ArtistPost(artistId, "unlinked", null, List.of()));
        var hidden = posts.save(new ArtistPost(artistId, "hidden project update", id, List.of()));
        jdbc.update("UPDATE posts SET hidden=true WHERE id=?", hidden.getId());
        mvc.perform(get("/api/v1/participations/{id}", ticket).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.latestProjectUpdate.content").value("this project"));
        jdbc.update("UPDATE projects SET status='TAKEN_DOWN' WHERE id=?", id);
        mvc.perform(get("/api/v1/participations/{id}", ticket).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.project.status").value("TAKEN_DOWN"))
                .andExpect(jsonPath("$.data.latestProjectUpdate").isEmpty());
    }

    @Test
    void doesNotGuessLinksForUnsupportedCarriersAndDocumentsTheTrackingContract() throws Exception {
        long id = ready();
        var fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long ticket = paidTicket(id, fan, "JP", 1, "PRODUCTION");
        mvc.perform(ship(owner(id), id, "JP", "other", 0, "Other", "ABC123", null)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/participations/{id}", ticket).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.delivery.trackingUrl").isEmpty());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/participations/{participationId}'].get.description")
                        .value(org.hamcrest.Matchers.containsString("INTERNATIONAL")))
                .andExpect(jsonPath("$.paths['/api/v1/participations/{participationId}/receipt'].post.description")
                        .value(org.hamcrest.Matchers.containsString("자동 수령 기간은 없습니다")));
    }

    private long ready() {
        long id = saveProject("PRODUCTION", 0);
        destination(id, "JP", 1);
        jdbc.update("UPDATE projects SET sample_completed_at=?, production_started_at=?, production_completed_at=?, departed_at=? WHERE id=?",
                CREATED_AT, CREATED_AT, CREATED_AT, CREATED_AT, id);
        return id;
    }

    private long noticeCount(long ticket) {
        return jdbc.queryForObject("SELECT count(*) FROM notifications WHERE target_type='PARTICIPATION' AND target_id=?", Long.class, ticket);
    }

    private MockHttpServletRequestBuilder ship(String token, long id, String country, String key, long version,
                                               String carrier, String number, String url) throws Exception {
        var body = new HashMap<String, Object>(Map.of("expectedVersion", version, "carrier", carrier, "trackingNumber", number));
        if (url != null) body.put("trackingUrl", url);
        return post(PROJECTS + "/{id}/countries/{country}/shipment", id, country).header("Authorization", token)
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    private int httpStatus(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    private String receive(String token, long ticket) throws Exception {
        return json.readTree(mvc.perform(post("/api/v1/participations/{id}/receipt", ticket).header("Authorization", token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).at("/data/receivedAt").asText();
    }

    private <T> List<T> parallel(Callable<T> first, Callable<T> second) throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> { start.await(); return first.call(); });
            var b = pool.submit(() -> { start.await(); return second.call(); });
            start.countDown();
            return List.of(a.get(25, TimeUnit.SECONDS), b.get(25, TimeUnit.SECONDS));
        }
    }
}
