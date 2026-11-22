package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.member.entity.Member;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

abstract class ProjectLifecycleTestSupport extends ProjectFeatureTestSupport {
    @Autowired ObjectMapper json;

    String owner(long projectId) {
        Long ownerId = jdbc.queryForObject("""
                SELECT a.member_id FROM artists a JOIN projects p ON p.artist_id = a.id WHERE p.id = ?
                """, Long.class, projectId);
        return bearer(members.findById(ownerId).orElseThrow());
    }

    long version(long projectId) {
        return jdbc.queryForObject("SELECT version FROM projects WHERE id = ?", Long.class, projectId);
    }

    MockHttpServletRequestBuilder updateStatus(String token, long id, String action, long version) throws Exception {
        return patch("/api/v1/artists/me/projects/{id}/status", id).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("action", action, "expectedVersion", version)));
    }

    void destination(long projectId, String countryCode, int quantity) {
        jdbc.update("""
                INSERT INTO project_countries (project_id, country_code, quantity, participant_count, shipping_tiers)
                VALUES (?, ?, ?, ?, %s)
                """.formatted(jsonParameter()), projectId, countryCode, quantity, quantity,
                "[{\"fromQuantity\":1,\"feePerUnit\":1000}]");
    }

    long paidTicket(long projectId, Member fan, String countryCode, int number, String status) {
        return ticketWithPayment(projectId, fan, countryCode, number, status, "PAID");
    }

    long ticketWithPayment(long projectId, Member fan, String countryCode, int number, String status, String paymentStatus) {
        jdbc.update("""
                INSERT INTO participations (project_id, member_id, participation_type, status, country_code, quantity,
                                            boarding_number, payment_method_type, boarded_at, created_at, updated_at)
                VALUES (?, ?, 'BOARDING', ?, ?, 1, ?, 'CARD', ?, ?, ?)
                """, projectId, fan.getId(), status, countryCode, number, CREATED_AT, CREATED_AT, CREATED_AT);
        long ticketId = jdbc.queryForObject("SELECT id FROM participations WHERE project_id = ? AND boarding_number = ?",
                Long.class, projectId, number);
        jdbc.update("""
                INSERT INTO payments (participation_id, payment_method_type, status, currency, unit_price, item_amount,
                                      bundle_shipping_fee, domestic_shipping_fee, duties_and_taxes, total_amount,
                                      payment_deadline, paid_at, created_at, updated_at)
                VALUES (?, 'CARD', ?, 'KRW', 10500, 10500, 1000, 0, 0, 11500, ?, ?, ?, ?)
                """, ticketId, paymentStatus, CREATED_AT.plusDays(1), "PAID".equals(paymentStatus) ? CREATED_AT : null,
                CREATED_AT, CREATED_AT);
        return ticketId;
    }
}
