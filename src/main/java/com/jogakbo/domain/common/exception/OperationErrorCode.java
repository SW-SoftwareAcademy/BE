package com.jogakbo.domain.common.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum OperationErrorCode implements BaseErrorCode {
    NOT_FOUND(HttpStatus.NOT_FOUND, "OPERATION404_50", "대상을 찾을 수 없습니다."),
    CONFLICT(HttpStatus.CONFLICT, "OPERATION409_50", "상태 또는 버전이 바뀌었거나 현재 처리할 수 없습니다."),
    REGISTRATION_POLICY_CHANGED(HttpStatus.CONFLICT, "OPERATION409_51", "배송 정책이 변경되었습니다. 다시 확인해 주세요.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
