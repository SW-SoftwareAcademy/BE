package com.jogakbo.domain.project;

import com.jogakbo.domain.auth.service.SessionService;
import com.jogakbo.domain.member.entity.ArtistStatus;
import com.jogakbo.domain.member.entity.Member;
import com.jogakbo.domain.member.entity.MemberStatus;
import com.jogakbo.domain.member.entity.MemberType;
import com.jogakbo.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=${PROJECT_READ_TEST_DB_URL:jdbc:h2:mem:project_read;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${PROJECT_READ_TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${PROJECT_READ_TEST_DB_USERNAME:sa}",
        "spring.datasource.password=${PROJECT_READ_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${PROJECT_READ_TEST_DDL_AUTO:create-drop}",
        "logging.level.org.hibernate.SQL=OFF",
        "app.exchange.krw-per-usd=1336.58",
        "app.exchange.jpy-per-usd=159.93",
        "app.exchange.php-per-usd=58.5"
})
@ActiveProfiles({"dev", "test"})
@AutoConfigureMockMvc
class ProjectQueryIntegrationTest {
    private static final String PROJECTS = "/api/v1/projects";
    private static final LocalDateTime START = LocalDateTime.of(2026, 11, 1, 12, 0);
    private static final LocalDateTime END = START.plusDays(14);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MemberRepository members;
    @Autowired SessionService sessions;
    @Value("${spring.datasource.driver-class-name}") String driver;

    @Test
    void listsOnlyVisibleStatusesWithDeterministicDeadlineOrderAndProgressAbove100Percent() throws Exception {
        long artist = saveArtist();
        long first = saveProject(artist, "first", "RECRUITING", 41, END);
        jdbc.update("UPDATE projects SET goal_quantity = 30 WHERE id = ?", first);
        long second = saveProject(artist, "second", "RECRUITING", 20, END);
        long failed = saveProject(artist, "failed", "FAILED", 5, END.minusDays(1));
        saveProject(artist, "hidden", "TAKEN_DOWN", 30, END.minusDays(1));
        if (!usesH2()) {
            saveProject(artist, "draft", "DRAFT", 0, END.minusDays(1));
        }

        mvc.perform(get(PROJECTS).param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].projectId").value(failed))
                .andExpect(jsonPath("$.data.content[0].status").value("CLOSED"))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(3))
                .andExpect(jsonPath("$.data.pageInfo.totalPages").value(3));
        mvc.perform(get(PROJECTS).param("page", "1").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].projectId").value(second));

        mvc.perform(get(PROJECTS).param("page", "2").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].projectId").value(first))
                .andExpect(jsonPath("$.data.content[0].thumbnailUrl").value("https://example.com/front.png"))
                .andExpect(jsonPath("$.data.content[0].achievementRate").value(137))
                .andExpect(jsonPath("$.data.content[0].unitPrice").value(10500))
                .andExpect(jsonPath("$.data.content[0].fundedAmount").value(430500));
    }

    @Test
    void displaysUnitPriceInTheViewerCurrencyWithoutChangingTheWonPrice() throws Exception {
        long project = saveProject(saveArtist(), "display price", "RECRUITING", 12, END);
        saveCountry(project, "JP", 12, 3);
        Member fan = saveMember(MemberType.FAN, "JP");
        String token = bearer(fan);

        mvc.perform(get(PROJECTS + "/{id}", project))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.displayPrice.currency").value("KRW"))
                .andExpect(jsonPath("$.data.displayPrice.amount").value(10500));

        jdbc.update("UPDATE members SET display_currency = 'USD' WHERE id = ?", fan.getId());
        mvc.perform(get(PROJECTS).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].unitPrice").value(10500))
                .andExpect(jsonPath("$.data.content[0].displayPrice.currency").value("USD"))
                .andExpect(jsonPath("$.data.content[0].displayGoalAmount.currency").value("USD"))
                .andExpect(jsonPath("$.data.content[0].displayPrice.amount").value(7.86));

        jdbc.update("UPDATE members SET display_currency = 'JPY' WHERE id = ?", fan.getId());
        mvc.perform(get(PROJECTS + "/{id}", project).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unitPrice").value(10500))
                .andExpect(jsonPath("$.data.displayPrice.currency").value("JPY"))
                .andExpect(jsonPath("$.data.recruitment.displayFundedAmount.currency").value("JPY"))
                .andExpect(jsonPath("$.data.shipping.countries[0].displayFeePerUnit.currency").value("JPY"))
                .andExpect(jsonPath("$.data.displayPriceTiers[0].unitPrice.currency").value("JPY"))
                .andExpect(jsonPath("$.data.displayPrice.amount").value(1256));

        jdbc.update("UPDATE members SET display_currency = 'PHP' WHERE id = ?", fan.getId());
        mvc.perform(get(PROJECTS).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].unitPrice").value(10500))
                .andExpect(jsonPath("$.data.content[0].displayPrice.currency").value("PHP"));
        mvc.perform(get(PROJECTS + "/{id}", project).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unitPrice").value(10500))
                .andExpect(jsonPath("$.data.displayPrice.currency").value("PHP"))
                .andExpect(jsonPath("$.data.recruitment.displayFundedAmount.currency").value("PHP"))
                .andExpect(jsonPath("$.data.shipping.countries[0].displayFeePerUnit.currency").value("PHP"))
                .andExpect(jsonPath("$.data.displayPriceTiers[0].unitPrice.currency").value("PHP"));
    }

    @Test
    void documentsTheSameFourDisplayCurrenciesForMemberSettingsAndConvertedPrices() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.MemberLocaleUpdateRequest.properties.displayCurrency.enum",
                        org.hamcrest.Matchers.containsInAnyOrder("KRW", "USD", "JPY", "PHP")))
                .andExpect(jsonPath("$.components.schemas.PriceDisplay.properties.currency.enum",
                        org.hamcrest.Matchers.containsInAnyOrder("KRW", "USD", "JPY", "PHP")));
    }

    @Test
    void usesStoredMoneyGoalAndExposesPeopleAndQuantitySeparately() throws Exception {
        long artist = saveArtist();
        long project = saveProject(artist, "money goal", "RECRUITING", 80, END);
        saveCountry(project, "JP", 80, 40);
        jdbc.update("UPDATE projects SET goal_amount = 1000000, goal_quantity = 1 WHERE id = ?", project);

        mvc.perform(get(PROJECTS).param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].goalAmount").value(1000000))
                .andExpect(jsonPath("$.data.content[0].currentQuantity").value(80))
                .andExpect(jsonPath("$.data.content[0].participantCount").value(40))
                .andExpect(jsonPath("$.data.content[0].fundedAmount").value(840000))
                .andExpect(jsonPath("$.data.content[0].achievementRate").value(84));
        mvc.perform(get(PROJECTS + "/{id}", project))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recruitment.goalAmount").value(1000000))
                .andExpect(jsonPath("$.data.recruitment.currentQuantity").value(80))
                .andExpect(jsonPath("$.data.recruitment.participantCount").value(40))
                .andExpect(jsonPath("$.data.recruitment.achievementRate").value(84));
    }
    @Test
    void rejectsEmptyPriceTiersForProjectsThatExposePricing() throws Exception {
        long artist = saveArtist();
        long project = saveProject(artist, "price tiers", "RECRUITING", 12, END);
        String updatePriceTiers = "UPDATE projects SET price_tiers = %s WHERE id = ?".formatted(jsonParameter());

        for (String invalidTiers : List.of("[]", "null")) {
            assertThatExceptionOfType(DataAccessException.class)
                    .isThrownBy(() -> jdbc.update(updatePriceTiers, invalidTiers, project))
                    .satisfies(error -> assertThat(error.getMostSpecificCause().getMessage())
                            .containsIgnoringCase("ck_projects_price_tiers_nonempty"));
        }

        mvc.perform(get(PROJECTS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].unitPrice").value(10500));
        mvc.perform(get(PROJECTS + "/{id}", project))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recruitment.goalAmount").value(900000));
    }

    @Test
    void returnsTwentyItemsByDefaultAndIdentifiesTheLastPage() throws Exception {
        long artist = saveArtist();
        long oldest = saveProject(artist, "scroll-0", "RECRUITING", 12, END);
        for (int index = 1; index <= 20; index++) {
            saveProject(artist, "scroll-" + index, "RECRUITING", 12, END);
        }

        mvc.perform(get(PROJECTS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(20))
                .andExpect(jsonPath("$.data.pageInfo.page").value(0))
                .andExpect(jsonPath("$.data.pageInfo.size").value(20))
                .andExpect(jsonPath("$.data.pageInfo.totalPages").value(2));

        mvc.perform(get(PROJECTS).param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].projectId").value(oldest))
                .andExpect(jsonPath("$.data.pageInfo.page").value(1))
                .andExpect(jsonPath("$.data.pageInfo.size").value(20))
                .andExpect(jsonPath("$.data.pageInfo.totalPages").value(2));
    }

    @Test
    void filtersByExplicitCountryOrTheSignedInFansLocation() throws Exception {
        long artist = saveArtist();
        long japan = saveProject(artist, "japan", "RECRUITING", 12, END);
        long usa = saveProject(artist, "usa", "RECRUITING", 10, END);
        saveCountry(japan, "JP", 12, 5);
        saveCountry(usa, "US", 10, 4);
        String token = bearer(saveMember(MemberType.FAN, "JP"));

        mvc.perform(get(PROJECTS).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].projectId").value(japan))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));

        mvc.perform(get(PROJECTS).param("countryCode", "us").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].projectId").value(usa))
                .andExpect(jsonPath("$.data.pageInfo.totalElements").value(1));

        mvc.perform(get(PROJECTS).param("countryCode", "PH").param("status", "RECRUITING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void returnsPaymentAndProductionFieldsOnlyForTheirStatuses() throws Exception {
        long artist = saveArtist();
        long payment = saveProject(artist, "payment", "PAYMENT", 120, END);
        long production = saveProject(artist, "production", "PRODUCTION", 105, END);
        saveCountry(payment, "JP", 40, 11);
        saveCountry(payment, "US", 80, 15);
        jdbc.update("UPDATE projects SET payment_deadline = ?, final_unit_price = ? WHERE id = ?",
                END.plusDays(2), 9400, payment);
        jdbc.update("UPDATE projects SET expected_shipping_date = ? WHERE id = ?",
                LocalDate.of(2026, 12, 15), production);

        mvc.perform(get(PROJECTS).param("status", "PAYMENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].projectId").value(payment))
                .andExpect(jsonPath("$.data.content[0].participantCount").value(26))
                .andExpect(jsonPath("$.data.content[0].paidCount").value(0))
                .andExpect(jsonPath("$.data.content[0].unitPrice").value(9400))
                .andExpect(jsonPath("$.data.content[0].paymentDeadline").exists())
                .andExpect(jsonPath("$.data.content[0].expectedShippingText").isEmpty());

        mvc.perform(get(PROJECTS).param("status", "PRODUCTION"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].projectId").value(production))
                .andExpect(jsonPath("$.data.content[0].unitPrice").value(9000))
                .andExpect(jsonPath("$.data.content[0].expectedShippingText").value("12월 발송 예정"))
                .andExpect(jsonPath("$.data.content[0].participantCount").value(0));
    }

    @Test
    void detailUsesProjectDataShippingTiersAndOnlyTheViewersFollow() throws Exception {
        long artist = saveArtist();
        long project = saveProject(artist, "detail", "RECRUITING", 45, END);
        saveCountry(project, "JP", 20, 12);
        saveCountry(project, "US", 25, 11);
        Member follower = saveMember(MemberType.FAN, "JP");
        jdbc.update("""
                INSERT INTO artist_follows (member_id, artist_id, notify_new_project, notify_production_update, created_at)
                VALUES (?, ?, true, true, ?)
                """, follower.getId(), artist, START);

        mvc.perform(get(PROJECTS + "/{id}", project).header("Authorization", bearer(follower)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.artist.artistId").value(artist))
                .andExpect(jsonPath("$.data.artist.following").value(true))
                .andExpect(jsonPath("$.data.priceTiers[0].fromQuantity").value(1))
                .andExpect(jsonPath("$.data.recruitment.participantCount").value(23))
                .andExpect(jsonPath("$.data.recruitment.fundedAmount").value(472500))
                .andExpect(jsonPath("$.data.recruitment.achievementRate").value(53))
                .andExpect(jsonPath("$.data.shipping.shippableToMyCountry").value(true))
                .andExpect(jsonPath("$.data.shipping.countries[0].countryCode").value("JP"))
                .andExpect(jsonPath("$.data.shipping.countries[0].feePerUnit").value(1500))
                .andExpect(jsonPath("$.data.shipping.countries[0].isMyCountry").value(true));

        mvc.perform(get(PROJECTS + "/{id}", project)
                        .header("Authorization", bearer(saveMember(MemberType.FAN, "PH"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.artist.following").value(false))
                .andExpect(jsonPath("$.data.shipping.shippableToMyCountry").value(false));

        mvc.perform(get(PROJECTS + "/{id}", project))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shipping.shippableToMyCountry").value(true))
                .andExpect(jsonPath("$.data.shipping.countries[0].isMyCountry").value(false));
    }

    @Test
    void showsFailureAndRedactsTakenDownDetails() throws Exception {
        long artist = saveArtist();
        long failed = saveProject(artist, "failed", "FAILED", 15, END);
        long takenDown = saveProject(artist, "taken down", "TAKEN_DOWN", 120, END);
        jdbc.update("UPDATE projects SET failure_reason = 'GOAL_NOT_REACHED' WHERE id = ?", failed);

        mvc.perform(get(PROJECTS + "/{id}", failed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"))
                .andExpect(jsonPath("$.data.failure.reason").value("GOAL_NOT_REACHED"))
                .andExpect(jsonPath("$.data.failure.currentQuantity").value(15));

        mvc.perform(get(PROJECTS + "/{id}", takenDown))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("taken down"))
                .andExpect(jsonPath("$.data.status").value("TAKEN_DOWN"))
                .andExpect(jsonPath("$.data.artist").isEmpty())
                .andExpect(jsonPath("$.data.imageUrls").isEmpty())
                .andExpect(jsonPath("$.data.unitPrice").isEmpty())
                .andExpect(jsonPath("$.data.recruitment").isEmpty())
                .andExpect(jsonPath("$.data.shipping").isEmpty());

        mvc.perform(get(PROJECTS + "/{id}", Long.MAX_VALUE)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROJECT404_01"));
        if (!usesH2()) {
            // DRAFT는 현재 ProjectStatus에 없으며 실제 MySQL CHECK도 저장을 허용하지 않는다.
            assertThatExceptionOfType(DataAccessException.class)
                    .isThrownBy(() -> saveProject(artist, "draft", "DRAFT", 0, END));
        }
    }

    @Test
    void rejectsUnknownFiltersAndDocumentsOptionalAuthInSwagger() throws Exception {
        for (var request : List.of(get(PROJECTS).param("status", "FAILED"), get(PROJECTS).param("sort", "POPULAR"),
                get(PROJECTS).param("countryCode", "XX"), get(PROJECTS).param("size", "101"),
                get(PROJECTS + "/{id}", 0))) {
            mvc.perform(request).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("GLOBAL400"));
        }
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/projects'].get.security[0]").isEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/projects'].get.parameters[?(@.name == 'countryCode')].schema.enum[*]")
                        .value(hasItem("US")))
                .andExpect(jsonPath("$.paths['/api/v1/projects/{projectId}'].get.security[1]['Bearer Authentication']")
                        .isArray())
                .andExpect(jsonPath("$.paths['/api/v1/projects'].post.summary").value("공동제작 등록"))
                .andExpect(jsonPath("$.paths['/api/v1/projects'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/artists/me/studio-items'].get.parameters[?(@.name == 'sort')].schema.enum[*]")
                        .value(hasItems("LATEST", "DEADLINE")))
                .andExpect(jsonPath("$.paths['/api/v1/artists/me/studio-items'].get.parameters[?(@.name == 'displayState')].schema.type")
                        .value(hasItem("array")))
                .andExpect(jsonPath("$.paths['/api/v1/artists/me/studio-items'].get.parameters[?(@.name == 'displayState')].schema.items.enum[*]")
                        .value(hasItem("PAYMENT_COMPLETE")))
                .andExpect(jsonPath("$.paths['/api/v1/artists/me/studio-items'].get.parameters[?(@.name == 'goodsType')].schema.items.enum[*]")
                        .value(hasItem("KEYRING")))
                .andExpect(jsonPath("$.paths['/api/v1/artists/me/projects/{projectId}/participations'].get.parameters[?(@.name == 'paymentFilter')].schema.enum[*]")
                        .value(hasItem("PAID")))
                .andExpect(jsonPath("$.paths['/api/v1/admin/studio-items'].get.parameters[?(@.name == 'onlyAttention')].schema.type")
                        .value(hasItem("boolean")))
                .andExpect(jsonPath("$.paths['/api/v1/projects/{projectId}/countries/{countryCode}/shipment'].post.parameters[?(@.name == 'countryCode')].schema.enum[*]")
                        .value(hasItem("JP")))
                .andExpect(jsonPath("$.components.schemas.ProjectRegistration.properties.shipCountryCodes.items.enum")
                        .value(hasItem("PH")))
                .andExpect(jsonPath("$.components.schemas.ProjectRegistrationGoodsInfo.properties.material.example")
                        .value("아크릴"))
                .andExpect(jsonPath("$.components.schemas.ProjectRegistered.properties.goalAmount.example").value(360000))
                .andExpect(jsonPath("$.components.schemas.StudioProjectCountry.properties.trackingNumber.example")
                        .value("EG12345678JP"))
                .andExpect(jsonPath("$.components.schemas.ShippingPolicyCountryUpdate.properties.countryCode.enum")
                        .value(hasItem("US")))
                .andExpect(jsonPath("$.components.schemas.PostCreateRequest.properties.notifyParticipants.default").value(false))
                .andExpect(jsonPath("$.paths['/api/v1/posts'].post.requestBody.content['application/json'].examples.sampleCompleted.value.productionMilestone")
                        .value("SAMPLE_COMPLETED"));
    }

    @BeforeEach
    void clearProjects() {
        jdbc.update("DELETE FROM likes WHERE target_type = 'PROJECT'");
        jdbc.update("DELETE FROM project_inquiries");
        jdbc.update("DELETE FROM project_countries");
        jdbc.update("DELETE FROM projects");
    }

    private long saveArtist() {
        Member artist = saveMember(MemberType.ARTIST, "KR");
        jdbc.update("""
                INSERT INTO artists (member_id, artist_name, follower_count, is_verified, created_at, updated_at)
                VALUES (?, ?, 0, true, ?, ?)
                """, artist.getId(), artist.getNickname(), START, START);
        return jdbc.queryForObject("SELECT id FROM artists WHERE member_id = ?", Long.class, artist.getId());
    }

    private long saveProject(long artist, String title, String status, int quantity, LocalDateTime deadline) {
        jdbc.update("""
                INSERT INTO projects (artist_id, title, goods_type, status, goal_quantity, current_quantity,
                                      price_tiers, image_urls, funding_start_at, funding_end_at, duties_included,
                                      like_count, created_at, updated_at)
                VALUES (?, ?, 'KEYRING', ?, 100, ?, %s, %s, ?, ?, true, 7, ?, ?)
                """.formatted(jsonParameter(), jsonParameter()), artist, title, status, quantity, """
                [{"fromQuantity":100,"unitPrice":9000},{"fromQuantity":1,"unitPrice":10500}]
                """, """
                ["https://example.com/front.png","https://example.com/back.png"]
                """, START, deadline, START, START);
        return jdbc.queryForObject("SELECT id FROM projects WHERE artist_id = ? AND title = ?", Long.class, artist, title);
    }

    private void saveCountry(long project, String country, int quantity, int participants) {
        jdbc.update("""
                INSERT INTO project_countries (project_id, country_code, quantity, participant_count, shipping_tiers)
                VALUES (?, ?, ?, ?, %s)
                """.formatted(jsonParameter()), project, country, quantity, participants, """
                [{"fromQuantity":20,"feePerUnit":1500},{"fromQuantity":1,"feePerUnit":2000}]
                """);
    }

    private String jsonParameter() {
        return usesH2() ? "? FORMAT JSON" : "CAST(? AS JSON)";
    }

    private boolean usesH2() {
        return "org.h2.Driver".equals(driver);
    }

    private Member saveMember(MemberType type, String countryCode) {
        String name = UUID.randomUUID().toString().substring(0, 18);
        Member member = Member.createLocal(name + "@example.com", "unused-password-hash", name, countryCode, "ko");
        member.configureSignup(type, null);
        ReflectionTestUtils.setField(member, "artistStatus", type == MemberType.ARTIST ? ArtistStatus.APPROVED : null);
        ReflectionTestUtils.setField(member, "status", MemberStatus.ACTIVE);
        return members.saveAndFlush(member);
    }

    private String bearer(Member member) {
        return "Bearer " + sessions.create(member).accessToken();
    }
}
