package com.jogakbo.domain.auth.google;

import com.jogakbo.domain.auth.exception.AuthErrorCode;
import com.jogakbo.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleIdTokenVerifierAdapterTest {
    @Test
    void malformedCredentialsUseTheInvalidGoogleTokenContract() {
        var adapter = new GoogleIdTokenVerifierAdapter("test-client");
        for (String token : java.util.List.of("not-a-jwt", "a.b.c", "")) {
            assertThatThrownBy(() -> adapter.verify(token)).isInstanceOf(CustomException.class)
                    .extracting(e -> ((CustomException) e).getErrorCode())
                    .isEqualTo(AuthErrorCode.INVALID_GOOGLE_TOKEN);
        }
    }
}
