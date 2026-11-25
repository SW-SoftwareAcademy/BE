package com.jogakbo.domain.project;

import com.jogakbo.domain.project.entity.ProjectCountry.ShippingTier;
import com.jogakbo.domain.project.entity.ProjectShippingPolicy;
import com.jogakbo.domain.project.repository.ProjectShippingPolicyRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:registration_policy;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "app.exchange.krw-per-usd=1250", "app.exchange.open-exchange-rates-app-id="
})
class RegistrationPolicyIntegrationTest extends ProjectLifecycleTestSupport {
    @Autowired ProjectShippingPolicyRepository policies;

    @Test
    void exposesOnlyTheCurrentSnapshotAndKeepsResidenceCountriesWithoutShipping() throws Exception {
        jdbc.update("DELETE FROM project_shipping_policies");
        policies.saveAndFlush(new ProjectShippingPolicy(3, Map.of("JP", List.of(new ShippingTier(1, 3000))), 11L));
        policies.saveAndFlush(new ProjectShippingPolicy(4, Map.of("US", List.of(new ShippingTier(1, 6000), new ShippingTier(10, 4500))), 12L));
        mvc.perform(get("/api/v1/countries?lang=en")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.countries.length()").value(4))
                .andExpect(jsonPath("$.data.countries[0].shippingSupported").value(false))
                .andExpect(jsonPath("$.data.countries[1].shippingSupported").value(true))
                .andExpect(jsonPath("$.data.countries[3].countryCode").value("KR"))
                .andExpect(jsonPath("$.data.countries[3].shippingSupported").value(false))
                .andExpect(jsonPath("$.data.registrationPolicy.version").value(4))
                .andExpect(jsonPath("$.data.registrationPolicy.shippingCountries.length()").value(1))
                .andExpect(jsonPath("$.data.registrationPolicy.shippingCountries[0].countryCode").value("US"))
                .andExpect(jsonPath("$.data.registrationPolicy.shippingCountries[0].shippingTiers[1].feePerUnit").value(4500))
                .andExpect(jsonPath("$.data.registrationPolicy.shippingCountries[0].dutiesIncluded").value(nullValue()))
                .andExpect(jsonPath("$.data.registrationPolicy.displayExchangeRate.rate").value("0.0008"))
                .andExpect(jsonPath("$.data.registrationPolicy.displayExchangeRate.asOf").value(nullValue()))
                .andExpect(jsonPath("$.data.registrationPolicy.updatedBy").doesNotExist());
    }

    @Test
    void unconfiguredShippingIsExplicitlyEmptyAndDoesNotInventARegistrationCountry() throws Exception {
        jdbc.update("DELETE FROM project_shipping_policies");
        mvc.perform(get("/api/v1/countries")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registrationPolicy.version").value(0))
                .andExpect(jsonPath("$.data.registrationPolicy.shippingCountries").isEmpty())
                .andExpect(jsonPath("$.data.countries[0].shippingSupported").value(false));
    }
}
