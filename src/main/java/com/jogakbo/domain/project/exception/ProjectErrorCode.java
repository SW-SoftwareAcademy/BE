package com.jogakbo.domain.project.exception;

import com.jogakbo.global.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ProjectErrorCode implements BaseErrorCode {
    PROJECT_NOT_FOUND(HttpStatus.NOT_FOUND, "PROJECT404_01", "공동제작을 찾을 수 없습니다."),
    STUDIO_PROJECT_NOT_FOUND(HttpStatus.NOT_FOUND, "PROJECT404_50", "대상을 찾을 수 없습니다."),
    STUDIO_CONFLICT(HttpStatus.CONFLICT, "PROJECT409_50", "상태 또는 버전이 바뀌었거나 현재 처리할 수 없습니다."),
    SOURCE_UNAVAILABLE(HttpStatus.CONFLICT, "PROJECT409_51", "연결할 원본을 현재 사용할 수 없습니다.");

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;
}
