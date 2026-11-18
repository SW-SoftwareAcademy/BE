package com.jogakbo.global.exception;

import lombok.Getter;

@Getter
public class CustomException extends RuntimeException {

    private final BaseErrorCode errorCode;
    private final transient Object data;

    public CustomException(BaseErrorCode errorCode) {
        this(errorCode, null);
    }

    public CustomException(BaseErrorCode errorCode, Object data) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
        this.data = data;
    }
}
