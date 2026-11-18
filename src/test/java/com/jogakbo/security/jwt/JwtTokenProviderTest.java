package com.jogakbo.security.jwt;

import com.jogakbo.domain.member.entity.Member;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class JwtTokenProviderTest {

    private static final String SECRET = "test-jwt-secret-key-with-at-least-32-characters";

    @Test
    @DisplayName("회원 정보로 액세스 토큰을 생성하고 다시 검증한다")
    void createAndParseAccessToken() {
        JwtTokenProvider tokenProvider = new JwtTokenProvider(SECRET, 1800L);
        Member member = Member.createLocal(
                "user@example.com",
                "encoded-password",
                "조각보",
                "KR",
                "ko"
        );
        ReflectionTestUtils.setField(member, "id", 1L);

        String token = tokenProvider.createAccessToken(member, "session-id");
        JwtTokenProvider.ParsedToken parsedToken = tokenProvider.parse(token);

        assertThat(parsedToken.memberId()).isEqualTo(1L);
        assertThat(parsedToken.role()).isEqualTo("USER");
        assertThat(parsedToken.sessionId()).isEqualTo("session-id");
    }
}
