package com.jogakbo.domain.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.domain.auth.entity.PasswordResetToken;
import com.jogakbo.domain.auth.repository.PasswordResetTokenRepository;
import com.jogakbo.domain.auth.service.SecretTokens;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.participation.entity.ParticipationStatus;
import com.jogakbo.domain.participation.service.FundingLifecycleService;
import com.jogakbo.domain.participation.repository.ParticipationRepository;
import com.jogakbo.domain.participation.repository.ParticipationPaymentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {"app.exchange.krw-per-usd=1000", "app.exchange.jpy-per-usd=100", "app.exchange.php-per-usd=58.5"})
class ParticipationIntegrationTest extends ProjectLifecycleTestSupport {
    private static final String QUOTE = PROJECTS + "/{id}/quote";
    private static final String BOARD = PROJECTS + "/{id}/participations";
    private static final String TICKETS = "/api/v1/participations";
    private static final String TICKET = TICKETS + "/{id}";
    private static final String PAYMENT = TICKET + "/payment";
    private static final String RECEIPT = TICKET + "/receipt";
    private static final String WITHDRAWAL = "/api/v1/members/me/withdrawal";
    private static final String WITHDRAWAL_CHECK = "/api/v1/members/me/withdrawal-check";
    private static final String SHIPPING_DATE = "/api/v1/artists/me/projects/{id}/shipping-date";
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    @Autowired ObjectMapper mapper;
    @Autowired com.jogakbo.domain.project.repository.ProjectRepository projectRecords;
    @Autowired ParticipationRepository participations;
    @Autowired FundingLifecycleService funding;
    @Autowired ParticipationPaymentRepository paymentRecords;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired PasswordResetTokenRepository passwordResetTokens;

    @Test
    void displaysQuoteAndTicketAmountsInTheSameCurrencyWithoutChangingStoredWonAmounts() throws Exception {
        long project = recruitingProject(2);
        Member member = saveMember(MemberType.FAN);
        jdbc.update("UPDATE members SET display_currency = 'JPY' WHERE id = ?", member.getId());
        String token = bearer(member);
        mvc.perform(get(QUOTE, project).param("quantity", "2").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAmount").value(28600))
                .andExpect(jsonPath("$.data.displayAmounts.totalAmount.currency").value("JPY"))
                .andExpect(jsonPath("$.data.displayAmounts.totalAmount.amount").value(2860))
                .andExpect(jsonPath("$.data.quantity").value(2))
                .andExpect(jsonPath("$.data.shipping.displayFeePerUnit.amount").value(150));
        var quoteResult=mvc.perform(get(QUOTE, project).param("quantity", "5").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.quantity").value(5))
                .andExpect(jsonPath("$.data.displayAmounts.itemAmount.currency").value("JPY"))
                .andExpect(jsonPath("$.data.displayAmounts.bundleShippingFee.currency").value("JPY"))
                .andExpect(jsonPath("$.data.displayAmounts.totalAmount.currency").value("JPY"))
                .andReturn();
        var quote=json.readTree(quoteResult.getResponse().getContentAsString()).path("data");
        assertThat(quote.at("/shipping/bundleShippingFee").asLong()).isEqualTo(5*quote.at("/shipping/feePerUnit").asLong());
        long id = ticketId(mvc.perform(boardRequest(project, token, 2, card(member)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.displayEstimatedAmount.currency").value("JPY")));
        closeRecruitment(project);
        mvc.perform(get(TICKET, id).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayAmounts.dutiesAndTaxes.amount").value(210));
        mvc.perform(get(PAYMENT, id).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayAmounts.totalAmount.amount").value(2860));
        mvc.perform(get(TICKETS + "/me").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].displayPaymentAmount.currency").value("JPY"));
    }

    @Test
    void quoteUsesProjectedShippingTierAndMemberCountry() throws Exception {
        long project = recruitingProject(10);
        String token = bearer(saveMember(MemberType.FAN));
        mvc.perform(get(QUOTE, project).param("quantity", "2").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countryCode").value("JP"))
                .andExpect(jsonPath("$.data.itemAmount").value(21000))
                .andExpect(jsonPath("$.data.shipping.countryQuantity").value(0))
                .andExpect(jsonPath("$.data.shipping.feePerUnit").value(1500))
                .andExpect(jsonPath("$.data.shipping.bundleShippingFee").value(3000))
                .andExpect(jsonPath("$.data.shipping.nextTierQuantity").value(5))
                .andExpect(jsonPath("$.data.dutiesAndTaxes").value(2100))
                .andExpect(jsonPath("$.data.totalAmount").value(28600))
                .andExpect(jsonPath("$.data.totalAmountUsd").isEmpty());

        mvc.perform(get(QUOTE, project).param("quantity", "6").header("Authorization", token))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PARTICIPATION400_01"));
        mvc.perform(get(QUOTE, project).param("quantity", "0").header("Authorization", token))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        mvc.perform(get(QUOTE, project).param("quantity", "1"))
                .andExpect(status().isUnauthorized());

        jdbc.update("UPDATE projects SET max_quantity_per_person = NULL WHERE id = ?", project);
        mvc.perform(get(QUOTE, project).param("quantity", "2147483647").header("Authorization", token))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));

        jdbc.update("UPDATE project_countries SET country_code = 'US' WHERE project_id = ?", project);
        mvc.perform(get(QUOTE, project).param("quantity", "1").header("Authorization", token))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTICIPATION409_02"));
    }

    @Test
    void phpPreferenceAppliesToQuoteBoardingAndTicketsWhileStoredAmountsStayInWon() throws Exception {
        long project = recruitingProject(2);
        Member member = saveMember(MemberType.FAN);
        jdbc.update("UPDATE members SET display_currency = 'PHP' WHERE id = ?", member.getId());
        String token = bearer(member);
        mvc.perform(get(QUOTE, project).param("quantity", "2").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAmount").value(28600))
                .andExpect(jsonPath("$.data.displayAmounts.totalAmount.currency").value("PHP"))
                .andExpect(jsonPath("$.data.displayAmounts.totalAmount.amount").value(1673.1))
                .andExpect(jsonPath("$.data.shipping.displayFeePerUnit.amount").value(87.75));
        long id = ticketId(mvc.perform(boardRequest(project, token, 2, card(member)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.displayEstimatedAmount.currency").value("PHP")));
        closeRecruitment(project);
        mvc.perform(get(TICKET, id).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayAmounts.dutiesAndTaxes.amount").value(122.85));
        mvc.perform(get(PAYMENT, id).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayAmounts.totalAmount.amount").value(1673.1));
        mvc.perform(get(TICKETS + "/me").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].displayPaymentAmount.currency").value("PHP"));
        assertThat(jdbc.queryForObject("SELECT currency FROM payments WHERE participation_id = ?", String.class, id))
                .isEqualTo("KRW");
    }

    @Test
    void registersGoalThenQueuesAndPromotesInOrderOnCancellation() throws Exception {
        long project = recruitingProject(2);
        Member owner = saveMember(MemberType.FAN);
        String ownerToken = bearer(owner);
        Member first = saveMember(MemberType.FAN);
        String firstToken = bearer(first);
        Member second = saveMember(MemberType.FAN);
        String secondToken = bearer(second);
        long card = card(owner);
        wallet(first);

        long accepted = ticketId(mvc.perform(boardRequest(project, ownerToken, 2, card))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("BOARDING"))
                .andExpect(jsonPath("$.data.boardingNumber").value(1))
                .andExpect(jsonPath("$.data.quantityToNextShippingTier").value(3)));
        closeRecruitment(project);
        mvc.perform(get(TICKET, accepted).header("Authorization", ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.data.amounts.totalAmount").value(28600));
        long waiting = ticketId(mvc.perform(usdcRequest(project, firstToken, 2))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("WAITING"))
                .andExpect(jsonPath("$.data.waitingNumber").value(1)));
        long secondWaiting = ticketId(mvc.perform(boardRequest(project, secondToken, 1, card(second)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.waitingNumber").value(2)));
        mvc.perform(get(QUOTE, project).param("quantity", "1").header("Authorization", ownerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.waiting").value(true))
                .andExpect(jsonPath("$.data.waitingCount").value(2))
                .andExpect(jsonPath("$.data.expectedWaitingNumber").value(3));
        mvc.perform(get(PROJECTS + "/{id}", project).header("Authorization", firstToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.myParticipation.participationId").value(waiting))
                .andExpect(jsonPath("$.data.waitingCount").value(2));
        mvc.perform(get(PROJECTS + "/{id}", project))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.myParticipation").isEmpty());
        verifyCounters(project, 2, 1);

        var cancel = mvc.perform(delete(TICKET, accepted).header("Authorization", ownerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED")).andReturn();
        assertThat(mvc.perform(delete(TICKET, accepted).header("Authorization", ownerToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())
                .isEqualTo(cancel.getResponse().getContentAsString());
        mvc.perform(get(TICKET, waiting).header("Authorization", firstToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PAYMENT_PENDING"))
                .andExpect(jsonPath("$.data.waitingNumber").isEmpty()).andExpect(jsonPath("$.data.boardingNumber").value(2));
        mvc.perform(get(TICKET, secondWaiting).header("Authorization", secondToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("WAITING"));
        LocalDateTime promoted = participations.findByIdAndMemberId(waiting, first.getId())
                .orElseThrow().getPromotedAt();
        var banner = mvc.perform(get(TICKETS + "/me").header("Authorization", firstToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pendingPayment.participationId").value(waiting))
                .andExpect(jsonPath("$.data.pendingPayment.count").value(1)).andReturn();
        String deadline = mapper.readTree(banner.getResponse().getContentAsString()).at("/data/pendingPayment/nearestDeadline").asText();
        assertThat(LocalDateTime.parse(deadline)).isEqualTo(promoted.plusHours(24));
        verifyCounters(project, 2, 1);
    }

    @Test
    void calculatesAllPromotedPaymentsFromFinalCountryQuantityWhenNextWaiterDoesNotFit() throws Exception {
        long project = recruitingProject(3);
        Member owner = saveMember(MemberType.FAN);
        Member first = saveMember(MemberType.FAN);
        Member second = saveMember(MemberType.FAN);
        Member third = saveMember(MemberType.FAN);
        String ownerToken = bearer(owner);
        String firstToken = bearer(first);
        String secondToken = bearer(second);
        String thirdToken = bearer(third);
        long accepted = ticketId(mvc.perform(boardRequest(project, ownerToken, 3, card(owner)))
                .andExpect(status().isCreated()));
        closeRecruitment(project);
        long firstWaiting = ticketId(mvc.perform(boardRequest(project, firstToken, 1, card(first)))
                .andExpect(status().isCreated()));
        long secondWaiting = ticketId(mvc.perform(boardRequest(project, secondToken, 1, card(second)))
                .andExpect(status().isCreated()));
        long thirdWaiting = ticketId(mvc.perform(boardRequest(project, thirdToken, 2, card(third)))
                .andExpect(status().isCreated()));

        mvc.perform(delete(TICKET, accepted).header("Authorization", ownerToken)).andExpect(status().isOk());
        for (var request : List.of(get(PAYMENT, firstWaiting).header("Authorization", firstToken),
                get(PAYMENT, secondWaiting).header("Authorization", secondToken))) {
            mvc.perform(request).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.amounts.shippingTierQuantity").value(2))
                    .andExpect(jsonPath("$.data.amounts.bundleShippingFee").value(1500));
        }
        mvc.perform(get(TICKET, thirdWaiting).header("Authorization", thirdToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("WAITING"));
        verifyCounters(project, 2, 2);
    }

    @Test
    void missingDutyRateRollsBackGoalOpeningAndWaitlistPromotion() throws Exception {
        long project = recruitingProject(2);
        Member first = saveMember(MemberType.FAN);
        Member second = saveMember(MemberType.FAN);
        Member waiting = saveMember(MemberType.FAN);
        String firstToken = bearer(first);
        String secondToken = bearer(second);
        String waitingToken = bearer(waiting);
        long secondCard = card(second);
        long firstTicket = ticketId(mvc.perform(boardRequest(project, firstToken, 1, card(first)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("BOARDING")));

        long secondTicket = ticketId(mvc.perform(boardRequest(project, secondToken, 1, secondCard))
                .andExpect(status().isCreated()));
        jdbc.update("UPDATE project_countries SET duties_tax_rate = NULL WHERE project_id = ?", project);
        assertThatThrownBy(() -> closeRecruitment(project)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM projects WHERE id = ?", String.class, project))
                .isEqualTo("RECRUITING");
        assertThat(jdbc.queryForList("SELECT status FROM participations WHERE project_id = ?", String.class, project))
                .containsExactly("BOARDING", "BOARDING");
        mvc.perform(get(PAYMENT, firstTicket).header("Authorization", firstToken)).andExpect(status().isNotFound());
        verifyCounters(project, 2, 2);

        jdbc.update("UPDATE project_countries SET duties_tax_rate = 0.1000 WHERE project_id = ?", project);
        closeRecruitment(project);
        long waitingTicket = ticketId(mvc.perform(boardRequest(project, waitingToken, 1, card(waiting)))
                .andExpect(status().isCreated()));
        jdbc.update("UPDATE project_countries SET duties_tax_rate = NULL WHERE project_id = ?", project);

        mvc.perform(delete(TICKET, secondTicket).header("Authorization", secondToken))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("GLOBAL500"));
        mvc.perform(get(TICKET, secondTicket).header("Authorization", secondToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PAYMENT_PENDING"));
        mvc.perform(get(TICKET, waitingTicket).header("Authorization", waitingToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("WAITING"));
        mvc.perform(get(PAYMENT, waitingTicket).header("Authorization", waitingToken)).andExpect(status().isNotFound());
        verifyCounters(project, 2, 2);
    }

    @Test
    void listsDepartureProgressForDistinctProjectsAndDefaultsMissingPaidTotalsToZero() throws Exception {
        long firstProject = recruitingProject(2);
        long secondProject = recruitingProject(1);
        Member fan = saveMember(MemberType.FAN);
        Member other = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long fanCard = card(fan);

        long first = ticketId(mvc.perform(boardRequest(firstProject, token, 1, fanCard))
                .andExpect(status().isCreated()));
        mvc.perform(boardRequest(firstProject, bearer(other), 1, card(other))).andExpect(status().isCreated());
        long second = ticketId(mvc.perform(boardRequest(secondProject, token, 1, fanCard))
                .andExpect(status().isCreated()));
        closeRecruitment(firstProject);
        closeRecruitment(secondProject);
        jdbc.update("UPDATE payments SET status = 'PAID' WHERE participation_id = ?", first);
        jdbc.update("UPDATE participations SET status = 'DEPARTURE_PENDING' WHERE id IN (?, ?)", first, second);

        mvc.perform(get(TICKETS + "/me").param("status", "DEPARTURE_PENDING").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].participationId").value(second))
                .andExpect(jsonPath("$.data.content[0].paidCount").value(0))
                .andExpect(jsonPath("$.data.content[0].participantCount").value(1))
                .andExpect(jsonPath("$.data.content[1].participationId").value(first))
                .andExpect(jsonPath("$.data.content[1].paidCount").value(1))
                .andExpect(jsonPath("$.data.content[1].participantCount").value(2));
    }

    @Test
    void boardsWithoutSavedCardAndRetainsCardChoiceWhenPaymentOpens() throws Exception {
        long project = recruitingProject(2);
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long id = ticketId(mvc.perform(request(project, token, """
                {"quantity": 2, "paymentMethodType": "CARD"}
                """)).andExpect(status().isCreated()));

        closeRecruitment(project);

        mvc.perform(get(PAYMENT, id).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("WAITING"))
                .andExpect(jsonPath("$.data.method.type").value("CARD"))
                .andExpect(jsonPath("$.data.method.card").isEmpty());
    }

    @Test
    void guardsOwnershipValidatesPaymentMethodAndKeepsSeparateHistoryAfterReboarding() throws Exception {
        long project = recruitingProject(5);
        Member owner = saveMember(MemberType.FAN);
        Member other = saveMember(MemberType.FAN);
        long card = card(owner);
        String ownerToken = bearer(owner);
        String otherToken = bearer(other);
        mvc.perform(boardRequest(project, otherToken, 1, card)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT404_01"));
        mvc.perform(usdcRequest(project, ownerToken, 1)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT404_01"));
        Member artist = saveMember(MemberType.ARTIST);
        mvc.perform(boardRequest(project, bearer(artist), 1, card)).andExpect(status().isNotFound());
        long id = ticketId(mvc.perform(boardRequest(project, ownerToken, 1, card)).andExpect(status().isCreated()));
        mvc.perform(boardRequest(project, ownerToken, 1, card)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARTICIPATION409_01"));
        for (var request : List.of(get(TICKET, id), delete(TICKET, id), post(RECEIPT, id), get(PAYMENT, id))) {
            mvc.perform(request.header("Authorization", otherToken)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("PARTICIPATION404_01"));
        }
        mvc.perform(delete(TICKET, id).header("Authorization", ownerToken)).andExpect(status().isOk());
        verifyCounters(project, 0, 0);
        long reboarded = ticketId(mvc.perform(boardRequest(project, ownerToken, 1, card))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.boardingNumber").value(2)));
        mvc.perform(get(TICKETS + "/me").header("Authorization", ownerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.counts.BOARDING").value(1))
                .andExpect(jsonPath("$.data.pageInfo.size").value(20))
                .andExpect(jsonPath("$.data.content[0].participationId").value(reboarded));
        mvc.perform(get(TICKETS + "/me").param("tab", "PAST").param("status", "CANCELLED_OR_FAILED")
                        .param("size", "1").header("Authorization", ownerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.counts.CANCELLED_OR_FAILED").value(1))
                .andExpect(jsonPath("$.data.pageInfo.totalPages").value(1))
                .andExpect(jsonPath("$.data.content[0].participationId").value(id))
                .andExpect(jsonPath("$.data.content[0].boardingNumber").isEmpty());
        mvc.perform(get(TICKETS + "/me").param("tab", "PAST").param("status", "BOARDING").header("Authorization", ownerToken))
                .andExpect(status().isBadRequest());
        mvc.perform(get(TICKETS + "/me").header("Authorization", otherToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void readsPersistedPaymentThenAcknowledgesShippedTicketIdempotently() throws Exception {
        long project = recruitingProject(2);
        Member owner = saveMember(MemberType.FAN);
        String token = bearer(owner);
        long card = card(owner);
        long id = ticketId(mvc.perform(boardRequest(project, token, 1, card)).andExpect(status().isCreated()));
        mvc.perform(get(PAYMENT, id).header("Authorization", token))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PAYMENT404_02"));
        mvc.perform(post(RECEIPT, id).header("Authorization", token))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTICIPATION409_05"));

        Member other = saveMember(MemberType.FAN);
        mvc.perform(boardRequest(project, bearer(other), 1, card(other))).andExpect(status().isCreated());
        closeRecruitment(project);
        mvc.perform(get(PAYMENT, id).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("WAITING"))
                .andExpect(jsonPath("$.data.amounts.shippingTierQuantity").value(2))
                .andExpect(jsonPath("$.data.amounts.totalAmount").value(15550))
                .andExpect(jsonPath("$.data.amounts.quotedTotalAmount").value(16050));

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("UPDATE payments SET status = 'PAID', paid_at = ? WHERE participation_id = ?", now, id);
        closeRecruitment(project);
        mvc.perform(get(PAYMENT, id).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.method.card.cardId").value(card))
                .andExpect(jsonPath("$.data.method.card.last4").value("4321"))
                .andExpect(jsonPath("$.data.amounts.totalAmount").value(15550))
                .andExpect(jsonPath("$.data.amounts.quotedTotalAmount").value(16050));
        mvc.perform(delete(TICKET, id).header("Authorization", token))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARTICIPATION409_04"));
        jdbc.update("UPDATE participations SET status = 'SHIPPED' WHERE id = ?", id);
        jdbc.update("UPDATE projects SET status = 'SHIPPED' WHERE id = ?", project);
        jdbc.update("UPDATE project_countries SET carrier = 'TEST', tracking_number = 'P123', shipped_at = ? WHERE project_id = ?",
                now, project);
        mvc.perform(get(TICKET, id).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.delivery.trackingNumber").value("P123"))
                .andExpect(jsonPath("$.data.timeline[5].current").value(true));

        var receipt = mvc.perform(post(RECEIPT, id).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("RECEIVED")).andReturn();
        assertThat(mvc.perform(post(RECEIPT, id).header("Authorization", token)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).isEqualTo(receipt.getResponse().getContentAsString());
        mvc.perform(get(TICKETS + "/me").param("tab", "PAST").param("status", "RECEIVED").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].status").value("RECEIVED"));
    }

    @Test
    void serializesDuplicateAndCompetingBoardingAcrossGoal() throws Exception {
        long project = recruitingProject(1);
        Member first = saveMember(MemberType.FAN);
        Member second = saveMember(MemberType.FAN);
        String firstToken = bearer(first);
        long firstCard = card(first);
        var requests = List.of(boardRequest(project, firstToken, 1, firstCard),
                boardRequest(project, firstToken, 1, firstCard),
                boardRequest(project, bearer(second), 1, card(second)));
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(requests.size())) {
            var responses = requests.stream().map(request -> pool.submit(() -> {
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                return mvc.perform(request).andReturn().getResponse().getStatus();
            })).toList();
            start.countDown();
            var statuses = List.of(responses.get(0).get(30, TimeUnit.SECONDS), responses.get(1).get(30, TimeUnit.SECONDS),
                    responses.get(2).get(30, TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(201, 201, 409);
        }
        verifyCounters(project, 2, 2);
        assertThat(jdbc.queryForList("SELECT status FROM participations WHERE project_id = ?", String.class, project))
                .containsExactlyInAnyOrder("BOARDING", "BOARDING");
    }

    @Test
    void publishesParticipationOptionsAndBearerAuthenticationInSwagger() throws Exception {
        var result = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes['Bearer Authentication'].scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/projects/{projectId}/quote'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/projects/{projectId}/participations'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/participations/me'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/participations/{participationId}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/participations/{participationId}'].delete").exists())
                .andExpect(jsonPath("$.paths['/api/v1/participations/{participationId}/receipt'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/participations/{participationId}/payment'].get").exists())
                .andReturn();
        JsonNode spec = mapper.readTree(result.getResponse().getContentAsString());
        Map<String, JsonNode> filters = new HashMap<>();
        spec.at("/paths/~1api~1v1~1participations~1me/get/parameters")
                .forEach(parameter -> filters.put(parameter.path("name").asText(), parameter.path("schema")));
        assertThat(filters.get("tab").path("enum")).extracting(JsonNode::asText).containsExactly("ACTIVE", "PAST");
        assertThat(filters.get("tab").path("default").asText()).isEqualTo("ACTIVE");
        var validStatuses = new ArrayList<>(ParticipationStatus.ACTIVE.stream().map(Enum::name).toList());
        validStatuses.addAll(List.of("RECEIVED", "CANCELLED_OR_FAILED", "DEPARTED", "RECRUIT_FAILED", "PAYMENT_EXPIRED"));
        assertThat(filters.get("status").path("enum")).extracting(JsonNode::asText)
                .containsExactlyInAnyOrderElementsOf(validStatuses);

        JsonNode examples = spec.at("/paths/~1api~1v1~1projects~1{projectId}~1participations/post"
                + "/requestBody/content/application~1json/examples");
        assertThat(examples.at("/CARD/value/paymentMethodType").asText()).isEqualTo("CARD");
        assertThat(examples.at("/CARD/value/cardId").isMissingNode()).isTrue();
        assertThat(examples.at("/USDC/value/paymentMethodType").asText()).isEqualTo("USDC");
        assertThat(examples.at("/USDC/value/cardId").isMissingNode()).isTrue();
        assertThat(spec.at("/components/schemas/BoardingRequest/properties/paymentMethodType/enum"))
                .extracting(JsonNode::asText).containsExactly("CARD", "USDC");
        assertThat(spec.at("/components/schemas/ProjectDetailResponseParticipation/properties/status/enum"))
                .extracting(JsonNode::asText).containsExactlyInAnyOrderElementsOf(
                        ParticipationStatus.ACTIVE.stream().map(Enum::name).toList());
    }

    @Test
    void waitsUntilRecruitmentDeadlineThenEvaluatesMoneyGoalAndKeepsArtistDeadline() throws Exception {
        long project = recruitingProject(1);
        jdbc.update("UPDATE projects SET goal_amount = 30000 WHERE id = ?", project);
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long id = ticketId(mvc.perform(boardRequest(project, token, 3, card(fan)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("BOARDING")));
        funding.advance(project, LocalDateTime.now());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments WHERE participation_id = ?", Long.class, id)).isZero();

        LocalDateTime cutoff = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime artistDeadline = cutoff.plusHours(72);
        jdbc.update("UPDATE projects SET funding_end_at = ?, payment_deadline = ? WHERE id = ?", cutoff, artistDeadline, project);
        var configured = participations.findByIdAndMemberId(id, fan.getId()).orElseThrow().getProject();
        LocalDateTime storedCutoff = configured.getFundingEndAt();
        LocalDateTime storedDeadline = configured.getPaymentDeadline();
        funding.advance(project, storedCutoff);
        funding.advance(project, storedCutoff);
        var response = mvc.perform(get(PAYMENT, id).header("Authorization", token))
                .andExpect(status().isOk()).andReturn();
        assertThat(LocalDateTime.parse(mapper.readTree(response.getResponse().getContentAsString())
                .at("/data/paymentDeadline").asText())).isEqualTo(storedCutoff.plusHours(24));
        assertThat(participations.findByIdAndMemberId(id, fan.getId()).orElseThrow().getProject().getPaymentDeadline())
                .isEqualTo(storedDeadline);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments WHERE participation_id = ?", Long.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM notifications WHERE target_type = 'PARTICIPATION'
                    AND target_id = ? AND notification_type = 'PAYMENT_REQUEST'
                """, Long.class, id)).isEqualTo(1);
    }

    @Test
    void failsMoneyGoalAtDeadlineEvenWhenLegacyQuantityGoalWasMet() throws Exception {
        long project = recruitingProject(1);
        jdbc.update("UPDATE projects SET goal_amount = 50000 WHERE id = ?", project);
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long id = ticketId(mvc.perform(boardRequest(project, token, 2, card(fan))).andExpect(status().isCreated()));
        closeRecruitment(project);
        mvc.perform(get(TICKET, id).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("RECRUIT_FAILED"));
        assertThat(jdbc.queryForObject("SELECT failure_reason FROM projects WHERE id = ?", String.class, project))
                .isEqualTo("GOAL_NOT_REACHED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments WHERE participation_id = ?", Long.class, id)).isZero();
    }

    @Test
    void reopensMissedRecruitmentWithSameBoardingAfterOwnerExtends() throws Exception {
        long project = recruitingProject(2);
        Member first = saveMember(MemberType.FAN);
        String token = bearer(first);
        long firstId = ticketId(mvc.perform(boardRequest(project, token, 1, card(first))).andExpect(status().isCreated()));
        closeRecruitment(project);
        mvc.perform(get(PROJECTS + "/{id}", project)).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CLOSED"));
        mvc.perform(get(TICKETS + "/me").param("tab", "PAST").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].participationId").value(firstId));
        String owner = owner(project);
        mvc.perform(extend(owner, project, "EXTEND_RECRUITMENT", LocalDateTime.now().minusDays(1))).andExpect(status().isBadRequest());
        mvc.perform(extend(owner, project, "EXTEND_RECRUITMENT", LocalDateTime.now().plusDays(1)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayState").value("RECRUITING"));
        mvc.perform(get(TICKETS + "/me").header("Authorization", token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].displayState").value("BOARDING"));
        Member second = saveMember(MemberType.FAN);
        mvc.perform(boardRequest(project, bearer(second), 1, card(second))).andExpect(status().isCreated());
        closeRecruitment(project);
        assertThat(paymentRecords.findByParticipationId(firstId)).isPresent();
    }

    @Test
    void extendsOverallPaymentWithoutResettingPersonalLimitsOrPaidRecords() throws Exception {
        long project = recruitingProject(2);
        Member paid = saveMember(MemberType.FAN);
        Member unpaid = saveMember(MemberType.FAN);
        Member queued = saveMember(MemberType.FAN);
        long paidId = ticketId(mvc.perform(boardRequest(project, bearer(paid), 1, card(paid))).andExpect(status().isCreated()));
        long unpaidId = ticketId(mvc.perform(boardRequest(project, bearer(unpaid), 1, card(unpaid))).andExpect(status().isCreated()));
        closeRecruitment(project);
        long queuedId = ticketId(mvc.perform(boardRequest(project, bearer(queued), 1, card(queued))).andExpect(status().isCreated()));
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        var oldDeadline = now.minusMinutes(1);
        var opened = now.minusHours(1);
        jdbc.update("UPDATE projects SET payment_opened_at = ?, payment_deadline = ? WHERE id = ?", opened, oldDeadline, project);
        jdbc.update("UPDATE payments SET status = 'PAID', paid_at = ? WHERE participation_id = ?", opened, paidId);
        jdbc.update("UPDATE payments SET payment_deadline = ? WHERE participation_id = ?", oldDeadline, unpaidId);
        funding.advance(project, now);
        mvc.perform(get(TICKETS + "/me").param("tab", "PAST").param("status", "PAYMENT_EXPIRED")
                        .header("Authorization", bearer(unpaid))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].displayState").value("PAYMENT_EXPIRED"))
                .andExpect(jsonPath("$.data.counts.PAYMENT_EXPIRED").value(1))
                .andExpect(jsonPath("$.data.counts.CANCELLED_OR_FAILED").value(1));
        var newDeadline = now.plusDays(2);
        // 연장한 결제 마감이 예상 발송일에 닿으면 날짜를 먼저 바꿔야 한다
        jdbc.update("UPDATE projects SET expected_shipping_date = ? WHERE id = ?", koreanDate(newDeadline), project);
        mvc.perform(extend(owner(project), project, "EXTEND_PAYMENT", newDeadline))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROJECT409_52"));
        mvc.perform(moveShipping(owner(project), project, koreanDate(newDeadline).plusDays(1))).andExpect(status().isOk());
        mvc.perform(extend(owner(project), project, "EXTEND_PAYMENT", newDeadline))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayState").value("PAYMENT"));
        var storedOpened = participations.findByIdAndMemberId(paidId, paid.getId()).orElseThrow().getProject().getPaymentOpenedAt();
        assertThat(paymentRecords.findByParticipationId(paidId).orElseThrow().getPaidAt()).isEqualTo(storedOpened);
        assertThat(paymentRecords.findByParticipationId(unpaidId).orElseThrow().getPaymentDeadline()).isEqualTo(storedOpened.plusHours(24));
        assertThat(paymentRecords.findByParticipationId(queuedId)).isEmpty();
        funding.advance(project, storedOpened.plusHours(24));
        assertThat(paymentRecords.findByParticipationId(queuedId).orElseThrow().getPaymentDeadline()).isEqualTo(storedOpened.plusHours(48));
    }

    @Test
    void movesTheShippingDateBeforeProductionAndKeepsAnExtendedRecruitmentAheadOfIt() throws Exception {
        long project = recruitingProject(2);
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        mvc.perform(boardRequest(project, token, 1, card(fan))).andExpect(status().isCreated());
        String owner = owner(project);
        LocalDate today = LocalDate.now(KOREA);
        // 모집 중의 결제 마감은 모집 마감 + 48시간. 한국 날짜로 그보다 뒤여야 한다. (DB 시각은 앱을 거쳐 읽는다)
        LocalDate paymentEnd = koreanDate(projectRecords.findById(project).orElseThrow().getFundingEndAt().plusHours(48));
        for (Object invalid : List.of(today, paymentEnd, "+10000-01-01", "2027/01/01", "")) {
            var refused = mvc.perform(moveShipping(owner, project, invalid)).andReturn().getResponse();
            assertThat(refused.getStatus()).as("%s %s", invalid, refused.getContentAsString()).isEqualTo(400);
        }
        LocalDate first = paymentEnd.plusDays(1);
        mvc.perform(moveShipping(token, project, first)).andExpect(status().isForbidden());
        mvc.perform(moveShipping(owner(saveProject("RECRUITING", 0)), project, first)).andExpect(status().isNotFound());
        mvc.perform(patch(SHIPPING_DATE, project).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedShippingDate\":\"" + first + "\",\"expectedVersion\":0}")).andExpect(status().isUnauthorized());
        mvc.perform(patch(SHIPPING_DATE, project).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedShippingDate\":\"" + first + "\",\"expectedVersion\":" + (version(project) + 1) + "}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROJECT409_50"));
        mvc.perform(moveShipping(owner, project, first)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expectedShippingDate").value(first.toString()));

        // 목표 미달로 연장 결정을 기다리는 동안에도 날짜를 바꿀 수 있다
        closeRecruitment(project);
        var deadline = LocalDateTime.now().plusDays(10).truncatedTo(ChronoUnit.SECONDS);
        mvc.perform(extend(owner, project, "EXTEND_RECRUITMENT", deadline)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROJECT409_52"))
                .andExpect(jsonPath("$.data.expectedShippingDate").value(first.toString()))
                .andExpect(jsonPath("$.data.paymentDeadline").exists());
        LocalDate extendedEnd = koreanDate(deadline.plusHours(48));
        mvc.perform(moveShipping(owner, project, extendedEnd)).andExpect(status().isOk());
        mvc.perform(extend(owner, project, "EXTEND_RECRUITMENT", deadline)).andExpect(status().isConflict());
        mvc.perform(moveShipping(owner, project, extendedEnd.plusDays(1))).andExpect(status().isOk());
        mvc.perform(extend(owner, project, "EXTEND_RECRUITMENT", deadline))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayState").value("RECRUITING"));

        // 제작을 시작했거나 실패를 확정한 공동제작은 바꿀 수 없다
        for (String closed : List.of("PRODUCTION", "SHIPPED", "FAILED", "TAKEN_DOWN")) {
            long other = saveProject(closed, 0);
            mvc.perform(moveShipping(owner(other), other, today.plusDays(90))).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("PROJECT409_50"));
        }
        // 결제가 한국 시간 새벽에 닫히면 그 한국 날짜는 받지 않는다 (서버가 UTC 면 전날로 보이는 시각)
        long edge = recruitingProject(2);
        LocalDate closing = today.plusDays(20);
        // DB 시각은 한국 시간 벽시계로 저장된다
        jdbc.update("UPDATE projects SET payment_deadline = ? WHERE id = ?", closing.atTime(0, 30), edge);
        mvc.perform(moveShipping(owner(edge), edge, closing)).andExpect(status().isBadRequest());
        mvc.perform(moveShipping(owner(edge), edge, closing.plusDays(1))).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/artists/me/projects/{projectId}/shipping-date'].patch").exists());
    }

    private static LocalDate koreanDate(LocalDateTime serverTime) {
        return serverTime.atZone(ZoneId.systemDefault()).withZoneSameInstant(KOREA).toLocalDate();
    }

    private MockHttpServletRequestBuilder moveShipping(String auth, long project, Object date) throws Exception {
        return patch(SHIPPING_DATE, project).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("expectedShippingDate", date.toString(), "expectedVersion", version(project))));
    }

    private MockHttpServletRequestBuilder extend(String owner, long project, String action, LocalDateTime deadline) throws Exception {
        return patch("/api/v1/artists/me/projects/{id}/status", project).header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(Map.of(
                        "action", action, "expectedVersion", version(project), "deadline", deadline.toString())));
    }

    @Test
    void promotesOnlyTheSameCountryAndNumbersEachCountryQueueIndependently() throws Exception {
        long project = recruitingProject(2);
        jdbc.update("""
                INSERT INTO project_countries (project_id, country_code, quantity, participant_count,
                    shipping_tiers, domestic_shipping_fee, duties_tax_rate)
                SELECT project_id, 'US', 0, 0, shipping_tiers, domestic_shipping_fee, duties_tax_rate
                FROM project_countries WHERE project_id = ? AND country_code = 'JP'
                """, project);
        Member japan = saveMember(MemberType.FAN);
        Member usa = saveMember(MemberType.FAN);
        usa.updateCountryCode("US");
        members.saveAndFlush(usa);
        String japanToken = bearer(japan);
        String usaToken = bearer(usa);
        long japanTicket = ticketId(mvc.perform(boardRequest(project, japanToken, 1, card(japan)))
                .andExpect(status().isCreated()));
        mvc.perform(boardRequest(project, usaToken, 1, card(usa))).andExpect(status().isCreated());
        closeRecruitment(project);

        Member usWaiting = saveMember(MemberType.FAN);
        usWaiting.updateCountryCode("US");
        members.saveAndFlush(usWaiting);
        long usId = ticketId(mvc.perform(boardRequest(project, bearer(usWaiting), 1, card(usWaiting)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.waitingNumber").value(1)));
        Member jpWaiting = saveMember(MemberType.FAN);
        long jpId = ticketId(mvc.perform(boardRequest(project, bearer(jpWaiting), 1, card(jpWaiting)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.waitingNumber").value(1)));
        mvc.perform(delete(TICKET, japanTicket).header("Authorization", japanToken)).andExpect(status().isOk());
        assertThat(participations.findByIdAndMemberId(usId, usWaiting.getId()).orElseThrow().getStatus())
                .isEqualTo(ParticipationStatus.WAITING);
        assertThat(participations.findByIdAndMemberId(jpId, jpWaiting.getId()).orElseThrow().getStatus())
                .isEqualTo(ParticipationStatus.PAYMENT_PENDING);
        assertThat(paymentRecords.findByParticipationId(usId)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT current_quantity FROM projects WHERE id = ?", Integer.class, project))
                .isEqualTo(2);
    }

    @Test
    void repeatedlyExpiresAndPromotesCardAndUsdcWithFreshPersonalDeadlines() throws Exception {
        long project = recruitingProject(1);
        jdbc.update("UPDATE projects SET payment_deadline = ? WHERE id = ?", LocalDateTime.now().plusDays(5), project);
        Member owner = saveMember(MemberType.FAN);
        long original = ticketId(mvc.perform(boardRequest(project, bearer(owner), 1, card(owner)))
                .andExpect(status().isCreated()));
        closeRecruitment(project);
        Member first = saveMember(MemberType.FAN);
        Member second = saveMember(MemberType.FAN);
        long firstId = ticketId(mvc.perform(boardRequest(project, bearer(first), 1, card(first)))
                .andExpect(status().isCreated()));
        wallet(second);
        long secondId = ticketId(mvc.perform(usdcRequest(project, bearer(second), 1))
                .andExpect(status().isCreated()));

        LocalDateTime firstCutoff = paymentRecords.findByParticipationId(original).orElseThrow().getPaymentDeadline();
        funding.advance(project, firstCutoff);
        funding.advance(project, firstCutoff);
        var firstPayment = paymentRecords.findByParticipationId(firstId).orElseThrow();
        assertThat(firstPayment.getPaymentDeadline()).isEqualTo(firstCutoff.plusHours(24));
        assertThat(participations.findByIdAndMemberId(original, owner.getId()).orElseThrow().getStatus())
                .isEqualTo(ParticipationStatus.EXPIRED);
        funding.advance(project, firstPayment.getPaymentDeadline());
        var secondPayment = paymentRecords.findByParticipationId(secondId).orElseThrow();
        assertThat(secondPayment.getPaymentDeadline()).isEqualTo(firstPayment.getPaymentDeadline().plusHours(24));
        assertThat(participations.findByIdAndMemberId(firstId, first.getId()).orElseThrow().getStatus())
                .isEqualTo(ParticipationStatus.EXPIRED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments WHERE participation_id = ?", Long.class, firstId))
                .isEqualTo(1);
        verifyCounters(project, 1, 1);
    }

    @Test
    void capsPromotedDeadlineAtArtistDeadlineAndEndsWaitingWhenPaymentAmountFallsShort() throws Exception {
        long project = recruitingProject(2);
        jdbc.update("UPDATE projects SET goal_amount = 13000 WHERE id = ?", project);
        Member paid = saveMember(MemberType.FAN);
        Member unpaid = saveMember(MemberType.FAN);
        long paidId = ticketId(mvc.perform(boardRequest(project, bearer(paid), 1, card(paid)))
                .andExpect(status().isCreated()));
        long unpaidId = ticketId(mvc.perform(boardRequest(project, bearer(unpaid), 1, card(unpaid)))
                .andExpect(status().isCreated()));
        closeRecruitment(project);
        Member first = saveMember(MemberType.FAN);
        Member second = saveMember(MemberType.FAN);
        long firstId = ticketId(mvc.perform(boardRequest(project, bearer(first), 1, card(first))).andExpect(status().isCreated()));
        long secondId = ticketId(mvc.perform(boardRequest(project, bearer(second), 1, card(second))).andExpect(status().isCreated()));
        jdbc.update("UPDATE payments SET status = 'PAID' WHERE participation_id = ?", paidId);
        LocalDateTime overall = participations.findByIdAndMemberId(paidId, paid.getId()).orElseThrow().getProject().getPaymentDeadline();
        funding.advance(project, overall.minusHours(2));
        assertThat(paymentRecords.findByParticipationId(firstId).orElseThrow().getPaymentDeadline()).isEqualTo(overall);
        funding.advance(project, overall);
        assertThat(jdbc.queryForObject("SELECT failure_reason FROM projects WHERE id = ?", String.class, project))
                .isEqualTo("PAYMENT_INCOMPLETE");
        mvc.perform(get(TICKETS + "/me").param("tab", "PAST").param("status", "RECRUIT_FAILED")
                        .header("Authorization", bearer(paid))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].displayState").value("RECRUIT_FAILED"))
                .andExpect(jsonPath("$.data.counts.RECRUIT_FAILED").value(1))
                .andExpect(jsonPath("$.data.counts.CANCELLED_OR_FAILED").value(1));
        mvc.perform(updateStatus(owner(project), project, "CONFIRM_FAILURE", version(project))).andExpect(status().isOk());
        assertThat(participations.findByIdAndMemberId(paidId, paid.getId()).orElseThrow().getStatus())
                .isEqualTo(ParticipationStatus.RECRUIT_FAILED);
        assertThat(participations.findByIdAndMemberId(unpaidId, unpaid.getId()).orElseThrow().getStatus())
                .isEqualTo(ParticipationStatus.EXPIRED);
        assertThat(participations.findByIdAndMemberId(secondId, second.getId()).orElseThrow().getStatus())
                .isEqualTo(ParticipationStatus.WAITING_ENDED);
        assertThat(paymentRecords.findByParticipationId(paidId).orElseThrow().getStatus().name()).isEqualTo("PAID");
        funding.advance(project, overall.plusDays(1));
    }

    @Test
    void finishesOnCollectedGoodsAmountAndLeavesProductionToArtist() throws Exception {
        long project = recruitingProject(3);
        jdbc.update("UPDATE projects SET goal_amount = 13000 WHERE id = ?", project);
        List<Member> fans = List.of(saveMember(MemberType.FAN), saveMember(MemberType.FAN), saveMember(MemberType.FAN));
        List<Long> ids = new ArrayList<>();
        for (Member fan : fans) {
            ids.add(ticketId(mvc.perform(boardRequest(project, bearer(fan), 1, card(fan))).andExpect(status().isCreated())));
        }
        closeRecruitment(project);
        jdbc.update("UPDATE payments SET status = 'PAID' WHERE participation_id IN (?, ?)", ids.get(0), ids.get(1));
        var projectState = participations.findByIdAndMemberId(ids.get(0), fans.getFirst().getId()).orElseThrow().getProject();
        funding.advance(project, projectState.getPaymentDeadline());
        var completed = participations.findByIdAndMemberId(ids.get(0), fans.getFirst().getId()).orElseThrow();
        assertThat(completed.getProject().getPaymentCompletedAt()).isNotNull();
        assertThat(completed.getProject().getStatus().name()).isEqualTo("PAYMENT");
        assertThat(completed.getStatus()).isEqualTo(ParticipationStatus.DEPARTURE_PENDING);
        Member late = saveMember(MemberType.FAN);
        mvc.perform(boardRequest(project, bearer(late), 1, card(late))).andExpect(status().isConflict());
    }

    @Test
    void serializesCompetingExpiryWorkersWithoutDuplicatePromotionOrPayment() throws Exception {
        long project = recruitingProject(1);
        Member owner = saveMember(MemberType.FAN);
        long original = ticketId(mvc.perform(boardRequest(project, bearer(owner), 1, card(owner))).andExpect(status().isCreated()));
        closeRecruitment(project);
        Member waiting = saveMember(MemberType.FAN);
        long waitingId = ticketId(mvc.perform(boardRequest(project, bearer(waiting), 1, card(waiting))).andExpect(status().isCreated()));
        LocalDateTime deadline = paymentRecords.findByParticipationId(original).orElseThrow().getPaymentDeadline();
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var workers = List.of(1, 2).stream().map(index -> pool.submit(() -> {
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                funding.advance(project, deadline);
                return true;
            })).toList();
            start.countDown();
            for (var worker : workers) {
                assertThat(worker.get(30, TimeUnit.SECONDS)).isTrue();
            }
        }
        assertThat(participations.findByIdAndMemberId(waitingId, waiting.getId()).orElseThrow().getStatus())
                .isEqualTo(ParticipationStatus.PAYMENT_PENDING);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payments WHERE participation_id = ?", Long.class, waitingId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM notifications WHERE target_type = 'PARTICIPATION'
                    AND target_id = ? AND notification_type = 'PAYMENT_REQUEST'
                """, Long.class, waitingId)).isEqualTo(1);
        verifyCounters(project, 1, 1);
    }

    @Test
    void blocksCountryChangeInEveryActiveStateAndAllowsItAfterReceipt() throws Exception {
        long project = recruitingProject(5);
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long id = ticketId(mvc.perform(boardRequest(project, token, 1, card(fan))).andExpect(status().isCreated()));
        for (ParticipationStatus state : ParticipationStatus.ACTIVE) {
            jdbc.update("UPDATE participations SET status = ? WHERE id = ?", state.name(), id);
            mvc.perform(patch("/api/v1/members/me/locale").header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"countryCode\":\"US\",\"displayCurrency\":\"USD\"}"))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MEMBER409_02"))
                    .andExpect(jsonPath("$.data.activeParticipationCount").value(1));
        }
        mvc.perform(patch("/api/v1/members/me/locale").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"countryCode\":\"jp\",\"preferredLanguage\":\"en\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.countryCode").value("JP"));
        assertThat(members.findById(fan.getId()).orElseThrow().getDisplayCurrency()).isEqualTo("KRW");
        jdbc.update("UPDATE participations SET status = 'SHIPPED' WHERE id = ?", id);
        mvc.perform(post(RECEIPT, id).header("Authorization", token)).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/members/me/locale").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"countryCode\":\"us\",\"displayCurrency\":\"USD\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.countryCode").value("US"))
                .andExpect(jsonPath("$.data.displayCurrency").value("USD"));
        assertThat(participations.findByIdAndMemberId(id, fan.getId()).orElseThrow().getCountryCode()).isEqualTo("JP");
    }

    @Test
    void summarizesOwnPastTicketsAndShowsOnlyTheNearestOpenPayment() throws Exception {
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long cardId = card(fan);
        Member other = saveMember(MemberType.FAN);
        String otherToken = bearer(other);

        long firstProject = recruitingProject(1);
        long secondProject = recruitingProject(1);
        long otherProject = recruitingProject(1);
        long firstTicket = ticketId(mvc.perform(boardRequest(firstProject, token, 1, cardId)).andExpect(status().isCreated()));
        long secondTicket = ticketId(mvc.perform(boardRequest(secondProject, token, 1, cardId)).andExpect(status().isCreated()));
        long otherTicket = ticketId(mvc.perform(boardRequest(otherProject, otherToken, 1, card(other)))
                .andExpect(status().isCreated()));
        closeRecruitment(firstProject);
        closeRecruitment(secondProject);
        closeRecruitment(otherProject);

        LocalDateTime openedAt = participations.findByIdAndMemberId(firstTicket, fan.getId()).orElseThrow()
                .getProject().getPaymentOpenedAt();
        LocalDateTime storedOpenedAt = jdbc.queryForObject("SELECT payment_opened_at FROM projects WHERE id = ?",
                LocalDateTime.class, firstProject);
        // Direct JDBC writes need to use the same storage time as Hibernate.
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime storedNow = now.plus(Duration.between(openedAt, storedOpenedAt));
        jdbc.update("UPDATE projects SET title = ?, payment_deadline = ? WHERE id = ?",
                "먼저 마감하는 프로젝트", storedNow.plusHours(1), firstProject);
        jdbc.update("UPDATE payments SET payment_deadline = ? WHERE participation_id = ?", storedNow.plusHours(4), firstTicket);
        jdbc.update("UPDATE payments SET payment_deadline = ? WHERE participation_id = ?", storedNow.plusHours(2), secondTicket);
        jdbc.update("UPDATE payments SET payment_deadline = ? WHERE participation_id = ?", storedNow.plusMinutes(15), otherTicket);

        long pastProject = recruitingProject(3);
        long cancelled = ticketId(mvc.perform(boardRequest(pastProject, token, 1, cardId)).andExpect(status().isCreated()));
        mvc.perform(delete(TICKET, cancelled).header("Authorization", token)).andExpect(status().isOk());
        long received = ticketId(mvc.perform(boardRequest(pastProject, token, 1, cardId)).andExpect(status().isCreated()));
        jdbc.update("UPDATE participations SET status = 'SHIPPED' WHERE id = ?", received);
        mvc.perform(post(RECEIPT, received).header("Authorization", token)).andExpect(status().isOk());

        long publicArtist = jdbc.queryForObject("SELECT artist_id FROM projects WHERE id = ?", Long.class, firstProject);
        long hiddenArtist = jdbc.queryForObject("SELECT artist_id FROM projects WHERE id = ?", Long.class, secondProject);
        for (long artist : List.of(publicArtist, hiddenArtist)) {
            mvc.perform(put("/api/v1/artists/{id}/follow", artist).header("Authorization", token)).andExpect(status().isOk());
        }
        jdbc.update("UPDATE members SET status = 'SUSPENDED' WHERE id = (SELECT member_id FROM artists WHERE id = ?)",
                hiddenArtist);

        var first = mvc.perform(get("/api/v1/members/me").header("Authorization", token)
                        .param("memberId", other.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.followingCount").value(1))
                .andExpect(jsonPath("$.data.summary.pastParticipationCount").value(2))
                .andExpect(jsonPath("$.data.pendingPayment.participationId").value(firstTicket))
                .andExpect(jsonPath("$.data.pendingPayment.projectTitle").value("먼저 마감하는 프로젝트"))
                .andReturn();
        var banner = mapper.readTree(first.getResponse().getContentAsString()).at("/data/pendingPayment");
        assertThat(LocalDateTime.parse(banner.get("paymentDeadline").asText())).isEqualTo(now.plusHours(1));

        for (String blockedCode : List.of("CARD_APPROVAL_CANCELLED", "CARD_APPROVAL_REVIEW", "CARD_CANCELLATION_PENDING")) {
            jdbc.update("UPDATE payments SET last_failure_code = ? WHERE participation_id = ?", blockedCode, firstTicket);
            mvc.perform(get("/api/v1/members/me").header("Authorization", token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.pendingPayment.participationId").value(secondTicket));
        }
        jdbc.update("UPDATE payments SET status = 'FAILED', last_failure_code = 'CARD_PAYMENT_FAILED' WHERE participation_id = ?",
                firstTicket);
        mvc.perform(get("/api/v1/members/me").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pendingPayment.participationId").value(firstTicket));
        jdbc.update("UPDATE payments SET status = 'WAITING', last_failure_code = NULL WHERE participation_id = ?", firstTicket);

        jdbc.update("UPDATE projects SET payment_deadline = ? WHERE id = ?", storedNow.minusMinutes(1), firstProject);
        mvc.perform(get("/api/v1/members/me").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pendingPayment.participationId").value(secondTicket));

        jdbc.update("UPDATE projects SET payment_deadline = ? WHERE id = ?", storedNow.plusHours(1), firstProject);
        jdbc.update("UPDATE payments SET payment_deadline = ? WHERE participation_id = ?", storedNow.minusMinutes(1), firstTicket);
        mvc.perform(get("/api/v1/members/me").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pendingPayment.participationId").value(secondTicket));

        jdbc.update("UPDATE payments SET status = 'PAID', paid_at = ? WHERE participation_id = ?", storedNow, secondTicket);
        var none = mvc.perform(get("/api/v1/members/me").header("Authorization", token)).andExpect(status().isOk()).andReturn();
        assertThat(mapper.readTree(none.getResponse().getContentAsString()).at("/data/pendingPayment").isNull()).isTrue();

        mvc.perform(get("/api/v1/members/me").header("Authorization", otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.followingCount").value(0))
                .andExpect(jsonPath("$.data.summary.pastParticipationCount").value(0))
                .andExpect(jsonPath("$.data.pendingPayment.participationId").value(otherTicket));
    }

    @Test
    void blocksWithdrawalForEveryActiveTicketStateAndUsesOnlyTheFansData() throws Exception {
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long id = ticketId(mvc.perform(boardRequest(recruitingProject(2), token, 1, card(fan)))
                .andExpect(status().isCreated()));
        Map<ParticipationStatus, String> blockerFields = Map.of(
                ParticipationStatus.BOARDING, "boardingCount",
                ParticipationStatus.WAITING, "boardingCount",
                ParticipationStatus.PAYMENT_PENDING, "pendingPaymentCount",
                ParticipationStatus.DEPARTURE_PENDING, "inProgressCount",
                ParticipationStatus.PRODUCTION, "inProgressCount",
                ParticipationStatus.SHIPPED, "inProgressCount");
        for (var blocker : blockerFields.entrySet()) {
            jdbc.update("UPDATE participations SET status = ? WHERE id = ?", blocker.getKey().name(), id);
            mvc.perform(get(WITHDRAWAL_CHECK).header("Authorization", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.withdrawable").value(false))
                    .andExpect(jsonPath("$.data.blockers." + blocker.getValue()).value(1))
                    .andExpect(jsonPath("$.data.blockers.walletBalanceUsdc").value("0"));
            mvc.perform(withdrawalRequest(token))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MEMBER409_03"));
        }
        assertThat(members.findById(fan.getId()).orElseThrow().getStatus()).isEqualTo(MemberStatus.ACTIVE);

        String other = bearer(saveMember(MemberType.FAN));
        mvc.perform(get(WITHDRAWAL_CHECK).header("Authorization", other).param("memberId", fan.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.withdrawable").value(true))
                .andExpect(jsonPath("$.data.blockers.boardingCount").value(0));
        mvc.perform(get(WITHDRAWAL_CHECK)).andExpect(status().isUnauthorized());
        mvc.perform(get(WITHDRAWAL_CHECK).header("Authorization", bearer(saveMember(MemberType.ARTIST))))
                .andExpect(status().isForbidden());
    }

    @Test
    void withdrawsWithoutRemovingHistoryAndRejectsExistingCredentials() throws Exception {
        String password = "withdraw-test1";
        Member fan = saveMember(MemberType.FAN);
        fan.changePassword(passwordEncoder.encode(password));
        members.saveAndFlush(fan);
        var session = sessions.create(fan);
        String token = "Bearer " + session.accessToken();
        String resetToken = "test-withdrawal-reset-token";
        String resetHash = SecretTokens.hash(resetToken);
        passwordResetTokens.saveAndFlush(PasswordResetToken.create(resetHash, fan.getId(), LocalDateTime.now()));

        long project = recruitingProject(1);
        long id = ticketId(mvc.perform(boardRequest(project, token, 1, card(fan))).andExpect(status().isCreated()));
        closeRecruitment(project);
        mvc.perform(delete(TICKET, id).header("Authorization", token)).andExpect(status().isOk());
        wallet(fan);
        mvc.perform(put("/api/v1/notifications/devices").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"platform\":\"ANDROID\",\"pushToken\":\"test-withdrawal-device\"}"))
                .andExpect(status().isOk());

        for (String body : List.of("{}", "{\"confirmed\":false}",
                mapper.writeValueAsString(Map.of("confirmed", true, "detail", "a".repeat(201))))) {
            mvc.perform(post(WITHDRAWAL).header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GLOBAL400"));
        }
        mvc.perform(get(WITHDRAWAL_CHECK).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.withdrawable").value(true));
        var result = mvc.perform(withdrawalRequest(token)).andExpect(status().isOk()).andReturn();
        assertThat(mapper.readTree(result.getResponse().getContentAsString()).at("/data").isNull()).isTrue();
        mvc.perform(withdrawalRequest(token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/members/me").header("Authorization", token)).andExpect(status().isUnauthorized());

        var withdrawn = members.findById(fan.getId()).orElseThrow();
        assertThat(withdrawn.getStatus()).isEqualTo(MemberStatus.WITHDRAWN);
        assertThat(withdrawn.getActiveSessionId()).isNull();
        assertThat(withdrawn.getEmail()).isEqualTo(fan.getEmail());
        assertThat(participations.findByIdAndMemberId(id, fan.getId()).orElseThrow().getStatus())
                .isEqualTo(ParticipationStatus.CANCELLED);
        assertThat(paymentRecords.findByParticipationId(id)).isPresent();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wallets WHERE member_id = ?", Long.class, fan.getId())).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM push_devices WHERE member_id = ?", Long.class, fan.getId())).isZero();

        mvc.perform(authRequest("/login", Map.of("email", fan.getEmail(), "password", password)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("AUTH403_01"));
        mvc.perform(authRequest("/tokens/refresh", Map.of("refreshToken", session.refreshToken())))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH401_04"));
        mvc.perform(authRequest("/password-reset-requests", Map.of("email", fan.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.expiresInSeconds").value(1800))
                .andExpect(jsonPath("$.data.resendAfterSeconds").value(60));
        mvc.perform(authRequest("/password-reset-tokens/verify", Map.of("token", resetToken)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH400_05"));
        mvc.perform(authRequest("/password-resets", Map.of("token", resetToken,
                        "password", "new-password1", "passwordConfirm", "new-password1")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AUTH400_05"));
        assertThat(passwordResetTokens.findById(resetHash).orElseThrow().getConsumedAt()).isNull();
    }

    @Test
    void rechecksStoredUsdcBalanceBeforeWithdrawal() throws Exception {
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        wallet(fan);
        mvc.perform(get(WITHDRAWAL_CHECK).header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.withdrawable").value(true));

        jdbc.update("UPDATE wallets SET balance_usdc = 42.5 WHERE member_id = ?", fan.getId());
        mvc.perform(withdrawalRequest(token))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MEMBER409_04"));
        mvc.perform(get(WITHDRAWAL_CHECK).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.withdrawable").value(false))
                .andExpect(jsonPath("$.data.blockers.walletBalanceUsdc").value("42.5"));
        assertThat(members.findById(fan.getId()).orElseThrow().getStatus()).isEqualTo(MemberStatus.ACTIVE);
    }

    @Test
    void serializesWithdrawalAndNewBoardingForTheSameFan() throws Exception {
        Member fan = saveMember(MemberType.FAN);
        String token = bearer(fan);
        long cardId = card(fan);
        long project = recruitingProject(2);
        var start = new CountDownLatch(1);

        try (var workers = Executors.newFixedThreadPool(2)) {
            var boarding = workers.submit(() -> {
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                return mvc.perform(boardRequest(project, token, 1, cardId)).andReturn().getResponse().getStatus();
            });
            var withdrawal = workers.submit(() -> {
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                return mvc.perform(withdrawalRequest(token)).andReturn().getResponse().getStatus();
            });
            start.countDown();
            int boardingStatus = boarding.get(30, TimeUnit.SECONDS);
            int withdrawalStatus = withdrawal.get(30, TimeUnit.SECONDS);
            MemberStatus memberStatus = members.findById(fan.getId()).orElseThrow().getStatus();
            long activeTickets = participations.countByMemberIdAndStatusIn(fan.getId(), ParticipationStatus.ACTIVE);
            if (withdrawalStatus == 200) {
                assertThat(boardingStatus).isIn(401, 403);
                assertThat(memberStatus).isEqualTo(MemberStatus.WITHDRAWN);
                assertThat(activeTickets).isZero();
            } else {
                assertThat(withdrawalStatus).isEqualTo(409);
                assertThat(boardingStatus).isEqualTo(201);
                assertThat(memberStatus).isEqualTo(MemberStatus.ACTIVE);
                assertThat(activeTickets).isOne();
            }
        }
    }

    private MockHttpServletRequestBuilder authRequest(String path, Map<String, String> body) throws Exception {
        return post("/api/v1/auth" + path).contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
    }

    private static MockHttpServletRequestBuilder withdrawalRequest(String token) {
        return post(WITHDRAWAL).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmed\":true,\"reason\":\"OTHER\"}");
    }

    private void closeRecruitment(long project) {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("UPDATE projects SET funding_end_at = ? WHERE id = ?", now, project);
        funding.advance(project, now);
    }

    private void verifyCounters(long project, int quantity, int fans) {
        assertThat(jdbc.queryForObject("SELECT current_quantity FROM projects WHERE id = ?", Integer.class, project))
                .isEqualTo(quantity);
        assertThat(jdbc.queryForObject("SELECT quantity FROM project_countries WHERE project_id = ?", Integer.class, project))
                .isEqualTo(quantity);
        assertThat(jdbc.queryForObject("SELECT participant_count FROM project_countries WHERE project_id = ?", Integer.class, project))
                .isEqualTo(fans);
    }

    private long recruitingProject(int goal) {
        long project = saveProject("RECRUITING", 0);
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("""
                UPDATE projects SET current_quantity = 0, goal_quantity = ?, max_quantity_per_person = 5,
                    funding_start_at = ?, funding_end_at = ? WHERE id = ?
                """, goal, now.minusDays(1), now.plusDays(1), project);
        jdbc.update("""
                INSERT INTO project_countries (project_id, country_code, quantity, participant_count, shipping_tiers,
                                               domestic_shipping_fee, duties_tax_rate)
                VALUES (?, 'JP', 0, 0, %s, 2500, 0.1000)
                """.formatted(jsonParameter()), project,
                "[{\"fromQuantity\":1,\"feePerUnit\":2000},{\"fromQuantity\":2,\"feePerUnit\":1500},{\"fromQuantity\":5,\"feePerUnit\":1000}]");
        return project;
    }

    private long card(Member member) {
        jdbc.update("INSERT INTO payment_cards (member_id, billing_key, brand, last4) VALUES (?, 'fixture-key', 'VISA', '4321')",
                member.getId());
        return jdbc.queryForObject("SELECT id FROM payment_cards WHERE member_id = ?", Long.class, member.getId());
    }

    private void wallet(Member member) {
        jdbc.update("INSERT INTO wallets (member_id, address, network, balance_usdc) VALUES (?, ?, 'TESTNET', 0)",
                member.getId(), "fixture-wallet-" + member.getId());
    }

    private long ticketId(ResultActions actions) throws Exception {
        return mapper.readTree(actions.andReturn().getResponse().getContentAsString()).at("/data/participationId").asLong();
    }

    private static MockHttpServletRequestBuilder boardRequest(long project, String token, int quantity, long card) {
        return request(project, token, """
                {"quantity": %d, "paymentMethodType": "CARD", "cardId": %d}
                """.formatted(quantity, card));
    }

    private static MockHttpServletRequestBuilder usdcRequest(long project, String token, int quantity) {
        return request(project, token, """
                {"quantity": %d, "paymentMethodType": "USDC"}
                """.formatted(quantity));
    }

    private static MockHttpServletRequestBuilder request(long project, String token, String body) {
        return post(BOARD, project).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
