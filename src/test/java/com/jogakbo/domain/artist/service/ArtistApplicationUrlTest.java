package com.jogakbo.domain.artist.service;

import com.jogakbo.global.exception.InvalidInputException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArtistApplicationUrlTest {
    @ParameterizedTest
    @ValueSource(strings = {"https://example", "http://localhost/portfolio", "https://127.0.0.1", "https://user:pass@example.com", "ftp://example.com", "https://-bad.example.com", "https://bad..example.com"})
    void rejectsIncompleteOrMalformedPublicPortfolioUrls(String url) {
        assertThatThrownBy(() -> ArtistApplicationService.optionalUrl("portfolioUrl", url))
                .isInstanceOf(InvalidInputException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://example.com/portfolio?q=1#works", "https://example.test", "https://sub.example.co.jp", "https://discord.gg/test", "https://xn--9n2bp8q.com/works"})
    void acceptsPublicDomainUrlsWithoutNetworkRequests(String url) {
        assertThat(ArtistApplicationService.optionalUrl("portfolioUrl", url)).isEqualTo(url);
    }
}
