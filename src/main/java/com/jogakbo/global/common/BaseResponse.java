package com.jogakbo.global.common;

import com.jogakbo.global.exception.BaseErrorCode;

import java.util.Objects;

public record BaseResponse<T>(
        boolean success,
        String code,
        String message,
        T data
) {

    private static final String SUCCESS_CODE = "SUCCESS";
    private static final String SUCCESS_MESSAGE = "요청이 성공적으로 처리되었습니다.";

    public static <T> BaseResponse<T> success(T data) {
        return new BaseResponse<>(true, SUCCESS_CODE, SUCCESS_MESSAGE, data);
    }

    public static <T> BaseResponse<T> success(String code, String message, T data) {
        return new BaseResponse<>(true, code, message, data);
    }

    public static <T> BaseResponse<T> failure(BaseErrorCode errorCode) {
        Objects.requireNonNull(errorCode, "errorCode는 null일 수 없습니다.");
        return failure(errorCode.getCode(), errorCode.getMessage());
    }

    public static <T> BaseResponse<T> failure(String code, String message) {
        return failure(code, message, null);
    }

    public static <T> BaseResponse<T> failure(String code, String message, T data) {
        return new BaseResponse<>(false, code, message, data);
    }
}
