package com.jogakbo.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jogakbo.global.common.BaseResponse;
import com.jogakbo.global.exception.GlobalErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException authenticationException
    ) throws IOException {
        com.jogakbo.global.exception.BaseErrorCode errorCode = request.getRequestURI().startsWith("/api/v1/web3/")
                ? com.jogakbo.domain.web3.exception.Web3ErrorCode.UNAUTHORIZED : GlobalErrorCode.AUTHENTICATION_REQUIRED;
        response.setStatus(errorCode.getHttpStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(), BaseResponse.failure(errorCode));
    }
}
