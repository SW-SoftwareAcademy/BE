package com.jogakbo.domain.file.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum FileErrorCode implements BaseErrorCode {
    UNSUPPORTED_TYPE(HttpStatus.BAD_REQUEST, "FILE400_01", "지원하지 않는 파일 형식입니다."),
    FILE_NOT_FOUND(HttpStatus.NOT_FOUND, "FILE404_01", "파일을 찾을 수 없습니다."),
    FILE_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "FILE413_01", "파일이 너무 큽니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
