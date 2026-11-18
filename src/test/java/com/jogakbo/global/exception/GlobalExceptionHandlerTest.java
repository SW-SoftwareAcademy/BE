package com.jogakbo.global.exception;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("커스텀 예외를 실제 HTTP 상태와 공통 응답으로 변환한다")
    void handleCustomException() throws Exception {
        mockMvc.perform(get("/test/custom"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("GLOBAL400"))
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    @DisplayName("요청 DTO 검증 오류를 필드 메시지와 함께 반환한다")
    void handleValidationException() throws Exception {
        mockMvc.perform(post("/test/validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"))
                .andExpect(jsonPath("$.message").value("name: 이름은 필수입니다."));
    }

    @Test
    @DisplayName("읽을 수 없는 JSON 요청은 안전한 메시지를 반환한다")
    void handleMalformedJson() throws Exception {
        mockMvc.perform(post("/test/validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid-json}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400_01"))
                .andExpect(jsonPath("$.message").value("요청 본문을 읽을 수 없습니다."));
    }

    @Test
    @DisplayName("예상하지 못한 예외의 내부 메시지는 응답에 노출하지 않는다")
    void hideUnexpectedExceptionDetails() throws Exception {
        mockMvc.perform(get("/test/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("GLOBAL500"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
    }

    @Test
    void argumentExceptionsRemainInternalButExplicitInputFailuresAreBadRequests() throws Exception {
        mockMvc.perform(get("/test/argument"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("GLOBAL500"))
                .andExpect(jsonPath("$.message").value("서버 내부 오류가 발생했습니다."));
        mockMvc.perform(get("/test/input"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL400"))
                .andExpect(jsonPath("$.message").value("agreements: 필수입니다."));
    }

    @RestController
    static class TestController {

        @GetMapping("/test/argument")
        void argument() { throw new IllegalArgumentException("internal connection details"); }

        @GetMapping("/test/input")
        void input() { throw new InvalidInputException("agreements: 필수입니다."); }

        @GetMapping("/test/custom")
        void customException() {
            throw new CustomException(GlobalErrorCode.INVALID_INPUT_VALUE);
        }

        @PostMapping("/test/validation")
        void validation(@Valid @RequestBody TestRequest request) {
        }

        @GetMapping("/test/unexpected")
        void unexpectedException() {
            throw new IllegalStateException("외부에 노출하면 안 되는 내부 메시지");
        }
    }

    record TestRequest(@NotBlank(message = "이름은 필수입니다.") String name) {
    }
}
