package com.jogakbo.global.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PageResponseTest {

    @Test
    @DisplayName("페이지 응답은 콘텐츠와 페이지 정보를 분리한다")
    void createPageResponse() {
        Page<String> page = new PageImpl<>(
                List.of("첫 번째", "두 번째"),
                PageRequest.of(1, 2),
                7
        );

        PageResponse<String> response = PageResponse.from(page);

        assertThat(response.content()).containsExactly("첫 번째", "두 번째");
        assertThat(response.pageInfo())
                .isEqualTo(new PageInfo(1, 2, 7, 4));
    }
}
