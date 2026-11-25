package com.jogakbo.domain.notification;

import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.terms.entity.MemberAgreement;
import com.jogakbo.domain.terms.repository.MemberAgreementRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationSettingsIntegrationTest extends NotificationApiTestSupport {
    private static final String SETTINGS = "/api/v1/notifications/settings";

    @Autowired MemberAgreementRepository agreements;
    @Autowired com.jogakbo.domain.terms.repository.PublishedTermsRepository publishedTerms;

    @Test
    void returnsSignupDefaultsAndRespectsMarketingWithdrawalAndPartialChanges() throws Exception {
        Member fan = saveFan();
        Member other = saveFan();
        String access = bearer(fan);
        // The manual MySQL schema enforces the terms foreign key; this is synthetic test content only.
        if (!publishedTerms.existsById("MARKETING")) {
            publishedTerms.saveAndFlush(com.jogakbo.domain.terms.entity.PublishedTerms.publish(
                    "MARKETING", "테스트 마케팅 동의", false, false, null));
        }
        agreements.saveAndFlush(MemberAgreement.of(fan.getId(), "MARKETING", true));
        LocalDateTime originalConsent = jdbc.queryForObject(
                "SELECT recorded_at FROM member_agreements WHERE member_id = ?", LocalDateTime.class, fan.getId());

        mvc.perform(get(SETTINGS).header("Authorization", access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentAlert").value(true))
                .andExpect(jsonPath("$.data.deadlineAlert").value(true))
                .andExpect(jsonPath("$.data.newProjectAlert").value(true))
                .andExpect(jsonPath("$.data.productionUpdateAlert").value(true))
                .andExpect(jsonPath("$.data.marketingAlert").value(true))
                .andExpect(jsonPath("$.data.marketingAgreedAt").isNotEmpty());
        mvc.perform(patch(SETTINGS).header("Authorization", access).contentType("application/json")
                        .content("""
                                {"paymentAlert":false,"marketingAlert":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentAlert").value(false))
                .andExpect(jsonPath("$.data.newProjectAlert").value(true))
                .andExpect(jsonPath("$.data.marketingAlert").value(false))
                .andExpect(jsonPath("$.data.marketingAgreedAt").isEmpty());
        assertThat(jdbc.queryForObject("SELECT marketing_withdrawn_at FROM members WHERE id = ?",
                LocalDateTime.class, fan.getId())).isNotNull();

        set(access, """
                {"marketingAlert":true}
                """);
        LocalDateTime renewed = jdbc.queryForObject(
                "SELECT marketing_agreed_at FROM members WHERE id = ?", LocalDateTime.class,
                fan.getId());
        set(access, """
                {"marketingAlert":true}
                """);
        assertThat(jdbc.queryForObject("SELECT marketing_agreed_at FROM members WHERE id = ?",
                LocalDateTime.class, fan.getId())).isEqualTo(renewed);
        assertThat(jdbc.queryForObject("SELECT recorded_at FROM member_agreements WHERE member_id = ?",
                LocalDateTime.class, fan.getId())).isEqualTo(originalConsent);
        mvc.perform(get(SETTINGS).header("Authorization", bearer(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentAlert").value(true))
                .andExpect(jsonPath("$.data.marketingAlert").value(false));
    }

    @Test
    void concurrentFirstUpdatesPreserveBothFields() throws Exception {
        String access = bearer(saveFan());
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var payment = executor.submit(() -> {
                start.await();
                set(access, "{\"paymentAlert\":false}");
                return null;
            });
            var deadline = executor.submit(() -> {
                start.await();
                set(access, "{\"deadlineAlert\":false}");
                return null;
            });
            start.countDown();
            payment.get(15, TimeUnit.SECONDS);
            deadline.get(15, TimeUnit.SECONDS);
        }
        mvc.perform(get(SETTINGS).header("Authorization", access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentAlert").value(false))
                .andExpect(jsonPath("$.data.deadlineAlert").value(false));
    }

    @Test
    void validatesSettingsAndDocumentsBothOperations() throws Exception {
        String access = bearer(saveFan());
        mvc.perform(get(SETTINGS)).andExpect(status().isUnauthorized());
        for (String body : new String[]{"{}", "{\"paymentAlert\":\"true\"}",
                "{\"paymentAlert\":false,\"deadlineAlert\":null}"}) {
            mvc.perform(patch(SETTINGS).header("Authorization", access).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        }
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + SETTINGS + "'].get").exists())
                .andExpect(jsonPath("$.paths['" + SETTINGS + "'].patch").exists());
    }

    private void set(String access, String body) throws Exception {
        mvc.perform(patch(SETTINGS).header("Authorization", access).contentType("application/json").content(body))
                .andExpect(status().isOk());
    }
}
