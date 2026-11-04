package com.jogakbo.global.common;

import com.jogakbo.global.exception.GlobalErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BaseResponseTest {

    @Test
    @DisplayName("성공 응답은 공통 코드와 데이터를 포함한다")
    void createSuccessResponse() {
        BaseResponse<String> response = BaseResponse.success("응답 데이터");

        assertThat(response.success()).isTrue();
        assertThat(response.code()).isEqualTo("SUCCESS");
        assertThat(response.message()).isEqualTo("요청이 성공적으로 처리되었습니다.");
        assertThat(response.data()).isEqualTo("응답 데이터");
    }

    @Test
    @DisplayName("실패 응답은 에러 코드와 null 데이터를 포함한다")
    void createFailureResponse() {
        BaseResponse<Void> response = BaseResponse.failure(GlobalErrorCode.INVALID_INPUT_VALUE);

        assertThat(response.success()).isFalse();
        assertThat(response.code()).isEqualTo("GLOBAL400");
        assertThat(response.message()).isEqualTo("입력값이 올바르지 않습니다.");
        assertThat(response.data()).isNull();
    }
}
