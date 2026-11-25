package com.jogakbo.domain.project;
import com.jogakbo.domain.member.entity.MemberType;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
// Test-only key with separate H2 schema; production key must be supplied externally.
@TestPropertySource(properties={"app.payout-account.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "spring.datasource.url=${PROJECT_FEATURE_TEST_DB_URL:jdbc:h2:mem:settlement_features;MODE=MySQL;DB_CLOSE_DELAY=-1}"})
class PayoutAccountIntegrationTest extends ReportTestSupport {
    static final String URL="/api/v1/artists/me/payout-account";
    @Test void accountIsEncryptedMaskedAndVersioned()throws Exception{
        long p=saveProject("RECRUITING",0);String token=owner(p);
        mvc.perform(get(URL).header("Authorization",token)).andExpect(status().isOk()).andExpect(jsonPath("$.data.bankAccount").isEmpty()).andExpect(jsonPath("$.data.version").value(0));
        String body=json.writeValueAsString(Map.of("bankName","은행","accountNumber","0000-0000 1234","holderName","예금주","expectedVersion",0));
        mvc.perform(put(URL).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accountNumberMasked").value("****1234")).andExpect(jsonPath("$.data.holderNameVerified").value(false)).andExpect(jsonPath("$.data.version").value(1));
        String cipher=sqlString("select account_number_ciphertext from artist_payout_accounts where artist_id=?",artistId(p));
        assertThat(cipher).doesNotContain("000000001234");
        mvc.perform(put(URL).header("Authorization",token).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
        mvc.perform(get(URL).header("Authorization",owner(saveProject("RECRUITING",0)))).andExpect(jsonPath("$.data.bankAccount").isEmpty());
        mvc.perform(get(URL).header("Authorization",bearer(saveMember(MemberType.FAN)))).andExpect(status().isForbidden());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }
    @Test void invalidInputDoesNotEchoAccount()throws Exception{
        String token=owner(saveProject("RECRUITING",0));String number="sensitive-invalid-account";
        var response=mvc.perform(put(URL).header("Authorization",token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("bankName","은행","accountNumber",number,"holderName","예금주","expectedVersion",0))))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain(number);
    }
}
