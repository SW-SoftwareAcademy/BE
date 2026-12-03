package com.jogakbo.domain.web3.exception;

import com.jogakbo.global.exception.CustomException;

/** 화면에 그대로 보여 줄 상황별 문구와 data 를 함께 담는 Web3 오류. */
public class Web3Exception extends CustomException {
    private final String detail;

    public Web3Exception(Web3ErrorCode code) {
        this(code, code.getMessage(), null);
    }

    public Web3Exception(Web3ErrorCode code, String message) {
        this(code, message, null);
    }

    public Web3Exception(Web3ErrorCode code, String message, Object data) {
        super(code, data);
        this.detail = message == null ? code.getMessage() : message;
    }

    @Override
    public String getMessage() {
        return detail;
    }
}
