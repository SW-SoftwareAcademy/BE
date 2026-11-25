package com.jogakbo.domain.notification.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum NotificationErrorCode implements BaseErrorCode {
    TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "NOTIFICATION404_50", "대상을 찾을 수 없습니다."),
    CONFLICT(HttpStatus.CONFLICT, "NOTIFICATION409_50", "상태·버전이 바뀌었거나 현재 처리할 수 없습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
