package com.jogakbo.domain.report.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ReportErrorCode implements BaseErrorCode {
    ALREADY_REPORTED(HttpStatus.CONFLICT, "REPORT409_01", "이미 신고한 대상입니다."),
    TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "REPORT404_50", "대상을 찾을 수 없습니다."),
    CONFLICT(HttpStatus.CONFLICT, "REPORT409_50", "상태·버전이 바뀌었거나 현재 처리할 수 없습니다.");
    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
