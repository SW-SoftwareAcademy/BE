package com.jogakbo.domain.settlement.service;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class PayoutAccountCipherTest {
    // Test-only key; never use for real payout accounts.
    private final String key="AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    @Test void randomIvAuthenticatedByArtistAndRoundtrip(){
        var cipher=new PayoutAccountCipher(key,"v1");var a=cipher.encrypt(1L,"000000001234");var b=cipher.encrypt(1L,"000000001234");
        assertThat(a.iv()).isNotEqualTo(b.iv());assertThat(a.ciphertext()).doesNotContain("000000001234");
        assertThat(cipher.decrypt(1L,a)).isEqualTo("000000001234");
        assertThatThrownBy(()->cipher.decrypt(2L,a)).hasMessage("정산 계좌 암호화 설정을 확인해 주세요.");
    }
    @Test void missingAndInvalidKeysRejectWithoutEcho(){
        for(String k:new String[]{"","invalid","AA=="})assertThatThrownBy(()->new PayoutAccountCipher(k,"v1").encrypt(1L,"000000001234"))
                .hasMessage("정산 계좌 암호화 설정을 확인해 주세요.");
    }
}
