package com.jogakbo.domain.project;

import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Notion 요청 (1) #1, #2, #4, #8, #9, #11. H2와 격리 MySQL에서 같은 HTTP 계약 검증. */
class FrontendApiFeedbackIntegrationTest extends AppFeedbackTestSupport {
    @Test
    void deletingAnArtistsAddressKeepsTheHistoricalTicketDestinationAndPreventsFurtherEdits() throws Exception {
        long p = saveProject("PAYMENT", 0);
        var member = saveMember(MemberType.ARTIST);
        String token = bearer(member);
        long t = paidTicket(p, member, "JP", 1, "DEPARTURE_PENDING");
        var address = data(mvc.perform(post("/api/v1/members/me/addresses").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"집","recipientName":"받는 사람","phoneNumber":"01012345678","countryCode":"JP","address":"원래 주소","isDefault":true}
                """)).andExpect(status().isCreated()).andReturn());
        long id = address.get("addressId").asLong();
        jdbc.update("update participations set address_id=? where id=?", id, t);
        mvc.perform(delete("/api/v1/members/me/addresses/{id}", id).header("Authorization", token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/members/me/addresses").header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.addresses").isEmpty());
        mvc.perform(get("/api/v1/participations/{id}", t).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.destination.addressSummary").value("원래 주소"));
        mvc.perform(patch("/api/v1/members/me/addresses/{id}", id).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"address\":\"변경\"}")).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("select address_id from participations where id=?", Long.class, t)).isEqualTo(id);
    }

    @Test
    void shortfallCompletionRollsBackAllTicketChangesWhenAPaymentNeedsReview() throws Exception {
        long p = saveProject("FAILED", 0);
        destination(p, "JP", 12);
        long first = ticketWithPayment(p, saveMember(MemberType.FAN), "JP", 1, "PAYMENT_PENDING", "ACTION_REQUIRED");
        long review = ticketWithPayment(p, saveMember(MemberType.FAN), "JP", 2, "PAYMENT_PENDING", "FAILED");
        var now = LocalDateTime.now();
        jdbc.update("update projects set payment_opened_at=?,payment_deadline=?,failure_decision_pending_at=?,failure_reason='PAYMENT_INCOMPLETE' where id=?",
                now.minusDays(2), now.minusHours(1), now.minusMinutes(30), p);
        jdbc.update("update payments set paid_at=? where participation_id=?", now.minusHours(2), review);
        mvc.perform(updateStatus(owner(p), p, "COMPLETE_PAYMENT", version(p))).andExpect(status().isConflict());
        assertThat(sqlString("select status from participations where id=?", first)).isEqualTo("PAYMENT_PENDING");
        assertThat(sqlString("select status from payments where participation_id=?", first)).isEqualTo("ACTION_REQUIRED");
        assertThat(sqlString("select status from projects where id=?", p)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("select current_quantity from projects where id=?", Integer.class, p)).isEqualTo(12);
    }

    @Test
    void recruitmentBelowGoalStillCannotAutomaticallyEnterPayment() {
        long p = saveProject("RECRUITING", 0);
        destination(p, "JP", 12);
        funding.advance(p, LocalDateTime.now());
        assertThat(sqlString("select status from projects where id=?", p)).isEqualTo("FAILED");
        assertThat(sqlString("select failure_reason from projects where id=?", p)).isEqualTo("GOAL_NOT_REACHED");
    }

    @org.springframework.beans.factory.annotation.Autowired
    com.jogakbo.domain.participation.service.FundingLifecycleService funding;
    @Test
    void artistsCanReadTheirFanFeedFollowAndBoardWithoutAccessToOtherTickets() throws Exception {
        long project = saveProject("RECRUITING", 0);
        open(project, LocalDateTime.now().plusDays(1));
        destination(project, "JP", 12);
        var artist = saveMember(MemberType.ARTIST);
        String token = bearer(artist);
        long target = artistOf(project);
        mvc.perform(put("/api/v1/artists/{id}/follow", target).header("Authorization", token)).andExpect(status().isOk());
        assertThat(recommendations.context(artist.getId()).fanId()).isEqualTo(artist.getId());
        mvc.perform(get("/api/v1/posts/feed").header("Authorization", token)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/members/me/followings").header("Authorization", token)).andExpect(status().isOk());
        var result = data(mvc.perform(post(PROJECTS + "/{id}/participations", project).header("Authorization", token)
                .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":1,\"paymentMethodType\":\"CARD\"}")).andExpect(status().isCreated()).andReturn());
        long ticket = result.get("participationId").asLong();
        mvc.perform(get("/api/v1/participations/me").param("tab", "ACTIVE").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].participationId").value(ticket))
                .andExpect(jsonPath("$.data.content[0].boardedAt").isNotEmpty());
        // 모집 중 뱃표는 paymentProgress 가 없어도 탑승 인원을 준다.
        long passengers = jdbc.queryForObject("select sum(participant_count) from project_countries where project_id=?", Long.class, project);
        assertThat(passengers).isPositive();
        mvc.perform(get("/api/v1/participations/{id}", ticket).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("BOARDING"))
                .andExpect(jsonPath("$.data.paymentProgress").isEmpty())
                .andExpect(jsonPath("$.data.participantCount").value((int) passengers))
                .andExpect(jsonPath("$.data.share.participantCount").value((int) passengers));
        mvc.perform(get("/api/v1/participations/{id}", ticket).header("Authorization", bearer(saveMember(MemberType.ARTIST))))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/participations/me").param("tab", "PAST").header("Authorization", token)).andExpect(status().isOk());
        mvc.perform(put("/api/v1/artists/{id}/follow", target).header("Authorization", admin())).andExpect(status().isForbidden());
        jdbc.update("update members set status='SUSPENDED' where id=?", artist.getId());
        mvc.perform(get("/api/v1/posts/feed").header("Authorization", token)).andExpect(status().isUnauthorized());
    }

    @org.springframework.beans.factory.annotation.Autowired
    com.jogakbo.domain.artist.repository.ArtistRecommendationRepository recommendations;

    @Test
    void latestOrdersMixedFeedByRegistrationTimeAndSearchesTitlesAndArtistNames() throws Exception {
        long p = saveProject("RECRUITING", 0);
        String term = "feed" + p;
        long a = artistOf(p);
        var now = LocalDateTime.now();
        open(p, now.plusDays(1));
        long s = survey(a, "KEYRING", List.of(), now.plusDays(2));
        jdbc.update("update projects set title=?,created_at=? where id=?", term + " first", now.minusDays(2), p);
        jdbc.update("update surveys set title=?,created_at=? where id=?", term + " second", now.minusDays(1), s);
        mvc.perform(get(PROJECTS).param("sort", "LATEST").param("keyword", term.toUpperCase()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].surveyId").value(s))
                .andExpect(jsonPath("$.data.content[1].projectId").value(p))
                .andExpect(jsonPath("$.data.content[0].createdAt").isNotEmpty());
        mvc.perform(get(PROJECTS).param("sort", "DEADLINE").param("keyword", term))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].projectId").value(p));
        String name = "artistSearch" + p;
        jdbc.update("update artists set artist_name=? where id=?", name, a);
        mvc.perform(get(PROJECTS).param("sort", "LATEST").param("keyword", name).param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pageInfo.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].projectId").value(p));
        mvc.perform(get(PROJECTS).param("status", "RECRUITING").param("sort", "LATEST").param("keyword", name))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].projectId").value(p));
        mvc.perform(get(PROJECTS).param("keyword", "%" + term)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty());
        mvc.perform(get(PROJECTS).param("keyword", "x".repeat(101))).andExpect(status().isBadRequest());
        mvc.perform(get(PROJECTS).param("sort", "UNKNOWN")).andExpect(status().isBadRequest());
    }

    @Test
    void countsShareEventsOnceOnRetriesAndConcurrentRequestsAndHidesTakenDownContent() throws Exception {
        long p = saveProject("RECRUITING", 0);
        String token = bearer(saveMember(MemberType.ARTIST));
        String key = UUID.randomUUID().toString();
        var pool = Executors.newFixedThreadPool(3);
        try {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (int i = 0; i < 3; i++) futures.add(pool.submit(() -> mvc.perform(post(PROJECTS + "/{id}/shares", p)
                    .header("Authorization", token).header("Idempotency-Key", key)).andReturn().getResponse().getStatus()));
            for (var f : futures) assertThat(f.get(20, TimeUnit.SECONDS)).isEqualTo(200);
        } finally { pool.shutdownNow(); }
        mvc.perform(get(PROJECTS + "/{id}", p)).andExpect(status().isOk()).andExpect(jsonPath("$.data.shareCount").value(1));
        mvc.perform(post(PROJECTS + "/{id}/shares", p).header("Authorization", token).header("Idempotency-Key", UUID.randomUUID()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.shareCount").value(2));
        mvc.perform(post(PROJECTS + "/{id}/shares", p).header("Idempotency-Key", key)).andExpect(status().isUnauthorized());
        mvc.perform(post(PROJECTS + "/{id}/shares", p).header("Authorization", token).header("Idempotency-Key", " "))
                .andExpect(status().isBadRequest());
        jdbc.update("update projects set status='TAKEN_DOWN' where id=?", p);
        mvc.perform(post(PROJECTS + "/{id}/shares", p).header("Authorization", token).header("Idempotency-Key", key)).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("select count(*) from project_shares where project_id=?", Long.class, p)).isEqualTo(2);
    }

    @Test
    void shippedViewersSeeNoRefundWhileOtherViewersKeepTheProjectSummary() throws Exception {
        long p = saveProject("TAKEN_DOWN", 0);
        destination(p, "JP", 1); destination(p, "US", 1);
        jdbc.update("update project_countries set shipped_at=? where project_id=? and country_code='JP'", LocalDateTime.now(), p);
        var shipped = saveMember(MemberType.ARTIST);
        var unshipped = saveMember(MemberType.FAN);
        paidTicket(p, shipped, "JP", 1, "SHIPPED"); paidTicket(p, unshipped, "US", 2, "PRODUCTION");
        jdbc.update("insert into moderation_refund_work(project_id,actor_id,reason,status,created_at) values(?,1,'test','IN_PROGRESS',?)", p, LocalDateTime.now());
        mvc.perform(get(PROJECTS + "/{id}", p).header("Authorization", bearer(shipped)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.refundStatus").value("NO_REFUND"));
        mvc.perform(get(PROJECTS + "/{id}", p).header("Authorization", bearer(unshipped)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.refundStatus").value("IN_PROGRESS"));
        mvc.perform(get(PROJECTS + "/{id}", p)).andExpect(status().isOk()).andExpect(jsonPath("$.data.refundStatus").value("IN_PROGRESS"));
    }

    @Test
    void artistCanAcceptPaymentShortfallOnlyAfterDeadlineAndThenStartProduction() throws Exception {
        long p = saveProject("PAYMENT", 0);
        destination(p, "JP", 12);
        var paid = saveMember(MemberType.FAN); var unpaid = saveMember(MemberType.FAN);
        long paidId = paidTicket(p, paid, "JP", 1, "DEPARTURE_PENDING");
        long unpaidId = ticketWithPayment(p, unpaid, "JP", 2, "PAYMENT_PENDING", "ACTION_REQUIRED");
        var now = LocalDateTime.now();
        jdbc.update("insert into participations(project_id,member_id,participation_type,status,country_code,quantity,waiting_number,payment_method_type,boarded_at,created_at,updated_at) "
                + "values(?,?,'WAITING','WAITING','JP',1,1,'CARD',?,?,?)", p, saveMember(MemberType.FAN).getId(), now, now, now);
        jdbc.update("update projects set payment_opened_at=?,payment_deadline=?,payment_capacity_quantity=12 where id=?", now.minusDays(2), now.plusDays(1), p);
        String token = owner(p);
        mvc.perform(updateStatus(token, p, "COMPLETE_PAYMENT", version(p))).andExpect(status().isConflict());
        jdbc.update("update projects set payment_deadline=? where id=?", now.minusHours(1), p);
        mvc.perform(get("/api/v1/artists/me/projects/{id}", p).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.allowedActions").value(org.hamcrest.Matchers.hasItem("COMPLETE_PAYMENT")));
        mvc.perform(updateStatus(owner(saveProject("RECRUITING", 0)), p, "COMPLETE_PAYMENT", version(p))).andExpect(status().isNotFound());
        long before = version(p);
        var closing = Executors.newFixedThreadPool(2);
        try {
            var codes = closing.invokeAll(List.<java.util.concurrent.Callable<Integer>>of(
                    () -> mvc.perform(updateStatus(token, p, "COMPLETE_PAYMENT", before)).andReturn().getResponse().getStatus(),
                    () -> mvc.perform(updateStatus(token, p, "COMPLETE_PAYMENT", before)).andReturn().getResponse().getStatus()));
            assertThat(List.of(codes.get(0).get(20, TimeUnit.SECONDS), codes.get(1).get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        } finally { closing.shutdownNow(); }
        mvc.perform(get("/api/v1/artists/me/projects/{id}", p).header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowedActions").value(org.hamcrest.Matchers.hasItem("START_PRODUCTION")));
        assertThat(sqlString("select status from participations where id=?", paidId)).isEqualTo("DEPARTURE_PENDING");
        assertThat(sqlString("select status from participations where id=?", unpaidId)).isEqualTo("EXPIRED");
        assertThat(sqlString("select status from payments where participation_id=?", unpaidId)).isEqualTo("EXPIRED");
        assertThat(sqlString("select status from participations where project_id=? and waiting_number=1", p)).isEqualTo("WAITING_ENDED");
        assertThat(jdbc.queryForObject("select count(*) from payment_refunds where project_id=?", Long.class, p)).isZero();
        mvc.perform(updateStatus(token, p, "COMPLETE_PAYMENT", before)).andExpect(status().isConflict());
        mvc.perform(updateStatus(token, p, "START_PRODUCTION", version(p))).andExpect(status().isOk());
        assertThat(sqlString("select status from participations where id=?", paidId)).isEqualTo("PRODUCTION");
    }

    /** 마감 직후 자동 전환보다 작가의 완료 처리가 먼저 오면, 같은 요청의 자동 처리가 목표를 채운 배를 완료한다. */
    @Test
    void artistCompletionSucceedsWhenTheGoalIsAlreadyMetAtTheDeadline() throws Exception {
        long p = saveProject("PAYMENT", 0);
        destination(p, "JP", 2);
        long paidId = paidTicket(p, saveMember(MemberType.FAN), "JP", 1, "DEPARTURE_PENDING");
        long unpaidId = ticketWithPayment(p, saveMember(MemberType.FAN), "JP", 2, "PAYMENT_PENDING", "ACTION_REQUIRED");
        var now = LocalDateTime.now();
        jdbc.update("insert into participations(project_id,member_id,participation_type,status,country_code,quantity,waiting_number,payment_method_type,boarded_at,created_at,updated_at) "
                + "values(?,?,'WAITING','WAITING','JP',1,1,'CARD',?,?,?)", p, saveMember(MemberType.FAN).getId(), now, now, now);
        jdbc.update("update projects set goal_quantity=1,payment_opened_at=?,payment_deadline=?,payment_capacity_quantity=2 where id=?",
                now.minusDays(2), now.minusHours(1), p);
        String token = owner(p);
        mvc.perform(get("/api/v1/artists/me/projects/{id}", p).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.allowedActions").value(org.hamcrest.Matchers.hasItem("COMPLETE_PAYMENT")));
        long before = version(p);
        mvc.perform(updateStatus(token, p, "COMPLETE_PAYMENT", before)).andExpect(status().isOk());
        assertThat(sqlString("select status from projects where id=?", p)).isEqualTo("PAYMENT");
        assertThat(jdbc.queryForObject("select payment_completed_at from projects where id=?", LocalDateTime.class, p)).isNotNull();
        assertThat(sqlString("select status from participations where id=?", paidId)).isEqualTo("DEPARTURE_PENDING");
        assertThat(sqlString("select status from participations where id=?", unpaidId)).isEqualTo("EXPIRED");
        assertThat(sqlString("select status from payments where participation_id=?", unpaidId)).isEqualTo("EXPIRED");
        assertThat(sqlString("select status from participations where project_id=? and waiting_number=1", p)).isEqualTo("WAITING_ENDED");
        assertThat(jdbc.queryForObject("select count(*) from payment_refunds where project_id=?", Long.class, p)).isZero();
        mvc.perform(updateStatus(token, p, "COMPLETE_PAYMENT", version(p))).andExpect(status().isConflict());
        mvc.perform(updateStatus(token, p, "START_PRODUCTION", version(p))).andExpect(status().isOk());
        assertThat(sqlString("select status from participations where id=?", paidId)).isEqualTo("PRODUCTION");
    }
}
