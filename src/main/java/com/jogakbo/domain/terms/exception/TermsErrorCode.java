package com.jogakbo.domain.terms.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum TermsErrorCode implements BaseErrorCode {

    // These errors are part of the existing signup API contract.
    REQUIRED_TERMS_MISSING(HttpStatus.BAD_REQUEST, "AUTH400_07", "필수 약관에 모두 동의해야 합니다."),
    SIGNUP_TERMS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "AUTH503_01",
            "가입 약관이 아직 준비되지 않았습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
