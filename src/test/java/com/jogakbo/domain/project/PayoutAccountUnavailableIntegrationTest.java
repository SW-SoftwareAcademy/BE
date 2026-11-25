package com.jogakbo.domain.project;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@TestPropertySource(properties={"app.payout-account.encryption-key=",
        "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:payout_unavailable;MODE=MySQL;DB_CLOSE_DELAY=-1}"})
class PayoutAccountUnavailableIntegrationTest extends ReportTestSupport {
    @Test void appStartsAndReadsButAccountWriteReturns503WithoutKey()throws Exception{
        String token=owner(saveProject("RECRUITING",0));
        mvc.perform(get(PayoutAccountIntegrationTest.URL).header("Authorization",token)).andExpect(status().isOk());
        mvc.perform(put(PayoutAccountIntegrationTest.URL).header("Authorization",token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bankName\":\"test bank\",\"accountNumber\":\"000000001234\",\"holderName\":\"test holder\",\"expectedVersion\":0}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("ARTIST503_50"));
    }
}
