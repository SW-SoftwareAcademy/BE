package com.jogakbo.domain.auth.exception;

import com.jogakbo.global.exception.CustomException;
import lombok.Getter;

@Getter
public class RetryAfterException extends CustomException {
    private final long retryAfterSeconds;

    public RetryAfterException(com.jogakbo.global.exception.BaseErrorCode code, long retryAfterSeconds) {
        super(code);
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    public RetryAfterException(com.jogakbo.global.exception.BaseErrorCode code, long retryAfterSeconds, Object data) {
        super(code, data);
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }
}
